import { getAccessToken } from '../auth/tokenStorage';
import { apiRequest, type ApiPath } from './client';
import { ApiError } from './errors';
import type { QueueStatus } from './types';

// 대기열(spec 6.17, R12·R13). 세 요청 모두 로그인이 필요해 토큰을 붙인다(auth: true, R6).
// 공연 번호는 공연 상세(getPerformance)처럼 경로 한 칸으로만 들어가게 인코딩한다.

function queuePath(performanceId: string | number): ApiPath {
  return `/api/performances/${encodeURIComponent(String(performanceId))}/queue`;
}

/** 줄 서기(POST). 이미 줄에 있거나 입장해 있으면 그대로 내 상태다(새로고침·여러 창에서도 같은 자리). */
export function joinQueue(performanceId: string | number): Promise<QueueStatus> {
  return apiRequest<QueueStatus>(queuePath(performanceId), { method: 'POST', auth: true });
}

/** 내 순서 확인(GET). 기다리는 사람의 '아직 기다린다' 신호도 된다. 줄에 없으면 404 NOT_FOUND다. */
export function checkQueue(performanceId: string | number): Promise<QueueStatus> {
  return apiRequest<QueueStatus>(queuePath(performanceId), { auth: true });
}

/**
 * 화면을 떠날 때의 줄 나가기·입장 반납(DELETE, spec 7.2·7.3·7.8). 응답을 기다리지 않는다.
 * - 페이지를 떠나도 요청이 끝까지 가도록 keepalive로 보낸다. 토큰은 부르는 순간 읽으므로, 로그아웃은 토큰을 지우기 전에 부른다.
 * - 저장된 토큰이 없으면 보내지 않는다(로그아웃 뒤, 401 AUTH_REQUIRED로 토큰이 지워짐).
 * - 로그인이 만료돼 401 AUTH_REQUIRED를 받으면 토큰만 지우고 로그인 화면으로 보내지 않는다. 사용자는 이미 고른 화면에 가 있다(결정 0632).
 * - 실패해도(오류 응답, 응답 없음) 넘기지 않는다. 남은 자리는 무응답(2분)이나 입장 만료(5분)로 정리된다(spec 6.17).
 *   ApiError가 아닌 예외는 코드 실수이므로 삼키지 않는다.
 */
export function leaveQueueOnLeave(performanceId: string | number): void {
  if (getAccessToken() === null) return;
  apiRequest<void>(queuePath(performanceId), {
    method: 'DELETE',
    auth: true,
    keepalive: true,
    redirectOnAuthRequired: false,
  }).catch((error: unknown) => {
    if (!(error instanceof ApiError)) throw error;
  });
}
