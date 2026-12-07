import { apiRequest } from './client';
import { ApiError } from './errors';
import type { CheckIn, PerformanceSummary } from './types';

/**
 * 입장 처리할 회차(GET /api/staff/performances, spec 6.18, R15). 맡은 공연장의 회차 중 지금이 입장 가능 시간(공연 당일)인 회차이고,
 * startsAt 오름차순이다. 로그인이 필요하고 직원만 쓴다(auth: true). 직원이 아니면 403 FORBIDDEN이다.
 */
export function getCheckInPerformances(): Promise<PerformanceSummary[]> {
  return apiRequest<PerformanceSummary[]>('/api/staff/performances', { auth: true });
}

/** 입장 처리할 표: QR 코드로 읽은 입장 코드나 예매번호(하이픈을 넣은 'YYYY-MMDD-NNNN-NNNN') 중 하나(spec 6.18) */
export type Ticket = { entryCode: string } | { reservationNumber: string };

/**
 * 고른 회차로 표 하나를 입장 처리한다(POST /api/staff/performances/{performanceId}/check-ins, spec 6.18, R15). 200이면 CheckIn이다.
 * performanceId는 화면 주소에서 받은 그대로 넘긴다. 경로 한 칸으로만 들어가도록 인코딩한다(getPerformance와 같다).
 * 거절은 ApiError로 넘긴다. 다른 회차·이미 입장의 덧붙임 항목은 wrongPerformanceOf·alreadyCheckedInAtOf로 읽는다.
 * 자동으로 다시 보내지 않는다. 같은 표를 다시 보내면 서버는 '이미 입장'으로 거절한다(성공을 다시 주지 않는다).
 */
export function checkIn(performanceId: string, ticket: Ticket): Promise<CheckIn> {
  return apiRequest<CheckIn>(`/api/staff/performances/${encodeURIComponent(performanceId)}/check-ins`, {
    method: 'POST',
    body: ticket,
    auth: true,
  });
}

/** 다른 회차의 거절에 덧붙은 표의 회차 가운데 화면이 쓰는 값(일시·장소). 검사한 값만 담는다. */
export interface WrongPerformance {
  startsAt: string;
  venue: string;
}

/**
 * 입장 처리의 409 WRONG_PERFORMANCE에 덧붙은 표의 회차의 일시·장소(spec 6.18). 다른 오류이거나, 항목이 없거나 모양이 맞지 않으면 null이다.
 * 화면은 null이면 덧붙임 없이 7.6 문구만 보인다.
 */
export function wrongPerformanceOf(error: unknown): WrongPerformance | null {
  if (!(error instanceof ApiError) || error.code !== 'WRONG_PERFORMANCE') return null;
  const performance = error.problem?.performance;
  if (typeof performance !== 'object' || performance === null) return null;
  const { startsAt, venue } = performance as Record<string, unknown>;
  if (!isInstant(startsAt) || typeof venue !== 'string') return null;
  return { startsAt, venue };
}

/**
 * 입장 처리의 409 ALREADY_CHECKED_IN에 덧붙은 먼저 입장한 시각(spec 6.18). 다른 오류이거나, 항목이 없거나 시각이 아니면 null이다.
 */
export function alreadyCheckedInAtOf(error: unknown): string | null {
  if (!(error instanceof ApiError) || error.code !== 'ALREADY_CHECKED_IN') return null;
  const checkedInAt = error.problem?.checkedInAt;
  return isInstant(checkedInAt) ? checkedInAt : null;
}

function isInstant(value: unknown): value is string {
  return typeof value === 'string' && !Number.isNaN(Date.parse(value));
}
