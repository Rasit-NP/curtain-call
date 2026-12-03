import { useCallback, useEffect, useEffectEvent, useRef, useState } from 'react';
import { ApiError, type ApiErrorCode } from '../../api/errors';
import { checkQueue, joinQueue } from '../../api/queue';
import { handleAuthRequired } from '../../auth/authRequired';
import { getAccessToken } from '../../auth/tokenStorage';
import type { QueueStatus } from '../../api/types';

/** 순서 확인 간격과 줄 서기를 다시 보내는 간격(spec 7.2·7.13). 앞 요청의 응답을 받은 뒤부터 센다. */
export const QUEUE_RETRY_MS = 3000;

/**
 * 좌석 선택 화면의 대기열 자리(spec 7.2 '대기열과 입장', 7.13).
 * - joining: 줄 서기 응답을 기다림. code가 있으면 그 실패 문구를 보이며 3초 뒤 다시 보낸다.
 * - waiting: 기다림. 3초마다 순서를 확인한다. code가 있으면 마지막 확인이 실패했다(표시는 그대로 두고 문구를 더한다).
 * - dropped: 순서 확인이 404(줄에 없음). '다시 줄 서기'를 기다린다.
 * - admitted: 입장. 배치도를 그리고 좌석 알림에 연결한다. 확인은 하지 않는다(입장은 확인 없이 5분 뒤 끝난다).
 * - closed: 더 줄을 설 수 없음(409 PERFORMANCE_STARTED, 줄 서기의 404 NOT_FOUND). 안내와 '공연 목록' 링크다.
 */
export type QueueView =
  | { kind: 'joining'; code: ApiErrorCode | null }
  | { kind: 'waiting'; ahead: number; code: ApiErrorCode | null }
  | { kind: 'dropped' }
  | { kind: 'admitted' }
  | { kind: 'closed'; code: ApiErrorCode };

export interface QueueCallbacks {
  /**
   * 입장했다. afterWaiting이면 기다리다 순서 확인으로 입장한 것이라 화면이 공연 상세를 다시 불러온 뒤 끝낸다(spec 7.13).
   * 끝나면 배치도로 바꾼다. 줄 서기에서 바로 입장했으면 가진 공연 상세로 곧바로 그린다(맞추기는 좌석 알림이 한다).
   */
  onAdmitted: (afterWaiting: boolean) => Promise<void> | void;
}

export interface Queue {
  view: QueueView;
  /** '다시 줄 서기': 맨 뒤로 다시 줄을 선다. 응답이 올 때까지 '불러오는 중입니다.'다. */
  rejoin: () => void;
  /**
   * 보낸 줄 서기의 응답(또는 실패)을 받으면 끝난다. 보낸 것이 없으면 곧바로 끝난다. 화면을 떠난 뒤에도 쓸 수 있다.
   * 떠날 때의 나가기를 이 뒤에 보내, 서버가 나가기를 줄 서기보다 먼저 처리해 떠난 사람이 입장하는 일을 막는다(결정 0632).
   */
  joinSettled: () => Promise<void>;
}

const JOINING: QueueView = { kind: 'joining', code: null };

/**
 * enabled가 되면 줄을 서고(POST), 기다리는 동안 순서를 확인한다(GET, spec 6.17·7.13).
 * - 확인은 앞 요청의 응답(또는 시간 제한 10초)을 받은 뒤 3초를 센다. 겹쳐 보내지 않는다.
 *   탭이 숨겨져도 멈추지 않고(브라우저가 늦출 수는 있다), 다시 보이면 기다리지 않고 바로 확인한다.
 * - 줄 서기의 503·응답 없음·그 밖의 오류는 문구를 보이며 3초 뒤 다시 보낸다(결정 0630의 2번). 409 PERFORMANCE_STARTED와 404는 closed다.
 * - 401 AUTH_REQUIRED는 공통 처리가 로그인 화면으로 보내므로 아무것도 바꾸지 않는다.
 * - 화면을 떠나면(또는 enabled가 false가 되면) 기다리던 요청과 타이머를 버린다. 줄 나가기(DELETE)는 화면이 라우터 이동으로 판단해 보낸다.
 */
/** 성공이든 실패든 promise가 끝나면 끝난다. */
function settled(promise: Promise<unknown>): Promise<void> {
  return promise.then(
    () => undefined,
    () => undefined,
  );
}

export function useQueue(performanceId: string, enabled: boolean, callbacks: QueueCallbacks): Queue {
  const [view, setView] = useState<QueueView>(JOINING);
  // '다시 줄 서기'마다 늘린다. 바뀌면 줄 서기부터 다시 시작한다.
  const [round, setRound] = useState(0);
  const [, setFatal] = useState<null>(null);
  // 응답을 기다리는 줄 서기. 화면을 떠나도 응답이 올 때까지 남는다.
  const pendingJoin = useRef<Promise<unknown> | null>(null);
  const onAdmitted = useEffectEvent((afterWaiting: boolean) => callbacks.onAdmitted(afterWaiting));

  useEffect(() => {
    if (!enabled) return;
    let active = true;
    let timer: ReturnType<typeof setTimeout> | undefined;
    // 순서를 확인하는 중(기다리는 동안 다음 확인을 예약하는 동안만 false)
    let waiting = false;
    let checking = false;

    /** ApiError가 아닌 예외는 코드 실수이므로 라우터의 오류 화면으로 넘긴다(useLoad와 같다). */
    const crash = (error: unknown) =>
      setFatal(() => {
        throw error;
      });

    const later = (task: () => Promise<void>) => {
      timer = setTimeout(() => {
        timer = undefined;
        if (active) void task();
      }, QUEUE_RETRY_MS);
    };

    const admit = async (afterWaiting: boolean) => {
      waiting = false;
      await onAdmitted(afterWaiting);
      if (active) setView({ kind: 'admitted' });
    };

    const apply = (status: QueueStatus, afterWaiting: boolean) => {
      if (status.status === 'ADMITTED') {
        void admit(afterWaiting);
        return;
      }
      waiting = true;
      setView({ kind: 'waiting', ahead: status.ahead, code: null });
      later(check);
    };

    const join = async () => {
      let status: QueueStatus;
      const sentToken = getAccessToken();
      const request = joinQueue(performanceId);
      pendingJoin.current = request;
      void settled(request).then(() => {
        if (pendingJoin.current === request) pendingJoin.current = null;
      });
      try {
        status = await request;
      } catch (error) {
        if (!active) return;
        if (!(error instanceof ApiError)) return crash(error);
        // 줄 서기의 401은 토큰만 지운 채 온다. 아직 이 화면이면 지금처럼 로그인 화면으로 보내고, 떠났으면 고른 화면에 둔다(결정 0632).
        if (error.code === 'AUTH_REQUIRED') return handleAuthRequired(sentToken);
        if (error.code === 'PERFORMANCE_STARTED' || error.code === 'NOT_FOUND') {
          setView({ kind: 'closed', code: error.code });
          return;
        }
        setView({ kind: 'joining', code: error.code });
        later(join);
        return;
      }
      if (active) apply(status, false);
    };

    const check = async () => {
      checking = true;
      let status: QueueStatus;
      try {
        status = await checkQueue(performanceId);
      } catch (error) {
        checking = false;
        if (!active) return;
        if (!(error instanceof ApiError)) return crash(error);
        if (error.code === 'AUTH_REQUIRED') return;
        if (error.code === 'NOT_FOUND' || error.code === 'PERFORMANCE_STARTED') {
          waiting = false;
          setView(error.code === 'NOT_FOUND' ? { kind: 'dropped' } : { kind: 'closed', code: error.code });
          return;
        }
        // 503·응답 없음·500 등: 표시는 그대로 두고 문구를 더한 뒤 3초 뒤 다시 확인한다(spec 7.13).
        const code = error.code;
        setView((current) => (current.kind === 'waiting' ? { ...current, code } : current));
        later(check);
        return;
      }
      checking = false;
      if (active) apply(status, true);
    };

    const onVisibilityChange = () => {
      if (document.visibilityState !== 'visible' || !waiting || checking || timer === undefined) return;
      clearTimeout(timer);
      timer = undefined;
      void check();
    };

    document.addEventListener('visibilitychange', onVisibilityChange);
    void join();
    return () => {
      active = false;
      clearTimeout(timer);
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, [performanceId, enabled, round]);

  // 줄 서기가 끝나면(성공, 실패 모두) 위에서 pendingJoin을 비운다. 그사이 더 나중에 보낸 줄 서기가 있으면 그것도 기다린다.
  const joinSettled = useCallback(async () => {
    while (pendingJoin.current !== null) await settled(pendingJoin.current);
  }, []);

  const rejoin = useCallback(() => {
    setView(JOINING);
    setRound((current) => current + 1);
  }, []);

  return { view, rejoin, joinSettled };
}
