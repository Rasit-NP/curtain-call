import { useCallback, useEffect, useEffectEvent, useRef, useState } from 'react';
import { connectSeatEvents, type SeatEventConnection } from '../../api/seatEvents';
import type { SeatStatusItem } from '../../api/types';

/** 다시 연결 간격(spec 7.2 '끊김', 결정 0442): 1·2·4·8초, 그 뒤로는 15초마다. 간격마다 0~1초를 무작위로 더한다. */
const RECONNECT_DELAYS_MS: readonly number[] = [1000, 2000, 4000, 8000];
const RECONNECT_DELAY_LATER_MS = 15_000;
const RECONNECT_JITTER_MS = 1000;
/** 끊긴 지 이만큼이 지나면 끊김 안내를 보여 준다(spec 7.2 '끊김 안내'). */
const DISCONNECTED_NOTICE_AFTER_MS = 5000;

export interface SeatEventsCallbacks {
  /** 연결이 열렸다. 화면은 공연 상세로 맞추고, 결과를 synced 또는 syncFailed로 이 연결 번호와 함께 알린다. */
  onOpen: (connectionId: number) => void;
  onSeats: (seats: SeatStatusItem[]) => void;
  /** 공연이 시작했다(R7). 이 훅은 연결을 닫고 더 연결하지 않는다. */
  onStarted: () => void;
}

export interface SeatEvents {
  /** 끊긴 지(한 번도 맞추지 못했으면 연결을 시작한 지) 5초가 넘었다. 맞추면 false가 된다. */
  disconnected: boolean;
  /** connectionId 연결로 공연 상세를 불러와 맞췄다. 끊김 안내를 지우고 다시 연결 간격을 처음으로 되돌린다. */
  synced: (connectionId: number) => void;
  /** connectionId 연결로 맞추지 못했다(그 밖의 오류, 응답 없음). 끊긴 것처럼 연결을 닫고 다시 연결한다. */
  syncFailed: (connectionId: number) => void;
}

interface Control {
  synced: (connectionId: number) => void;
  syncFailed: (connectionId: number) => void;
}

const IDLE: Control = { synced: () => {}, syncFailed: () => {} };

/**
 * 좌석 알림(spec 6.16)에 연결해 두고, 끊기면 다시 연결한다(spec 7.2 '실시간 반영', 결정 0442).
 * - enabled인 동안 연결 하나를 열어 둔다. false가 되거나 화면을 떠나면 닫고 기다리던 다시 연결도 그만둔다.
 * - error가 오면(끊김, 서버의 거절) 그 연결을 닫고 직접 다시 연결한다. 브라우저의 자동 다시 연결에 맡기지 않는다.
 *   거절 응답 뒤에는 브라우저가 다시 연결하지 않아, 두 경우를 같은 간격으로 다루려는 것이다.
 * - 다시 연결을 기다리는 동안 브라우저가 다시 온라인이 되거나 탭이 다시 보이면 바로 연결한다.
 * - 연결 번호는 연결마다 늘어난다. 지난 연결로 맞춘 결과(synced·syncFailed)는 무시한다.
 */
export function useSeatEvents(performanceId: string, enabled: boolean, callbacks: SeatEventsCallbacks): SeatEvents {
  const [disconnected, setDisconnected] = useState(false);
  const control = useRef<Control>(IDLE);
  const onOpen = useEffectEvent((connectionId: number) => callbacks.onOpen(connectionId));
  const onSeats = useEffectEvent((seats: SeatStatusItem[]) => callbacks.onSeats(seats));
  const onStarted = useEffectEvent(() => callbacks.onStarted());

  useEffect(() => {
    if (!enabled) return;
    let connectionId = 0;
    let connection: SeatEventConnection | null = null;
    // 맞춘 뒤 연달아 실패한 수. 다시 연결 간격을 고른다.
    let failures = 0;
    let retryTimer: ReturnType<typeof setTimeout> | undefined;
    // 맞추지 못한 동안 끊김 안내까지 남은 시간을 센다. 화면을 연 때부터 맞출 때까지도 센다.
    let noticeTimer: ReturnType<typeof setTimeout> | undefined;
    let outOfSync = false;

    const startCounting = () => {
      if (outOfSync) return;
      outOfSync = true;
      noticeTimer = setTimeout(() => setDisconnected(true), DISCONNECTED_NOTICE_AFTER_MS);
    };

    const closeConnection = () => {
      connection?.close();
      connection = null;
    };

    const connect = () => {
      retryTimer = undefined;
      connectionId += 1;
      const id = connectionId;
      connection = connectSeatEvents(performanceId, {
        onOpen: () => onOpen(id),
        onSeats: (seats) => onSeats(seats),
        onStarted: () => {
          // 서버가 이어서 연결을 닫는다. 그 error로 다시 연결하지 않게 먼저 닫는다.
          stop();
          onStarted();
        },
        onError: () => lose(id),
      });
    };

    const lose = (id: number) => {
      if (id !== connectionId || connection === null) return;
      closeConnection();
      startCounting();
      failures += 1;
      const delay = RECONNECT_DELAYS_MS[failures - 1] ?? RECONNECT_DELAY_LATER_MS;
      retryTimer = setTimeout(connect, delay + Math.floor(Math.random() * RECONNECT_JITTER_MS));
    };

    const stop = () => {
      closeConnection();
      clearTimeout(retryTimer);
      clearTimeout(noticeTimer);
      retryTimer = undefined;
      control.current = IDLE;
    };

    const reconnectNow = () => {
      if (retryTimer === undefined) return;
      clearTimeout(retryTimer);
      connect();
    };
    const onVisibilityChange = () => {
      if (document.visibilityState === 'visible') reconnectNow();
    };

    control.current = {
      synced: (id) => {
        if (id !== connectionId || connection === null) return;
        failures = 0;
        outOfSync = false;
        clearTimeout(noticeTimer);
        setDisconnected(false);
      },
      syncFailed: lose,
    };
    window.addEventListener('online', reconnectNow);
    document.addEventListener('visibilitychange', onVisibilityChange);
    startCounting();
    connect();

    return () => {
      stop();
      window.removeEventListener('online', reconnectNow);
      document.removeEventListener('visibilitychange', onVisibilityChange);
    };
  }, [performanceId, enabled]);

  const synced = useCallback((connectionId: number) => control.current.synced(connectionId), []);
  const syncFailed = useCallback((connectionId: number) => control.current.syncFailed(connectionId), []);
  return { disconnected: enabled && disconnected, synced, syncFailed };
}
