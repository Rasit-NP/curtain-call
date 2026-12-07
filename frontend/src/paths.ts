// 앱 화면 경로(spec 7.1). 로그인 화면 경로는 src/auth/loginRedirect.ts의 LOGIN_PATH다.

/** 공연 목록 */
export const HOME_PATH = '/';

/** 내 예매(로그인 필요) */
export const RESERVATIONS_PATH = '/reservations';

/** 예매 상세(로그인 필요) 라우트 경로 */
export const RESERVATION_PATH = '/reservations/:reservationId';

/** 예매 상세(로그인 필요, spec 7.12) */
export function reservationPath(reservationId: number): string {
  return `/reservations/${reservationId}`;
}

/**
 * 예매 상세가 예매를 취소하거나 선물하고 내 예매로 옮길 때 넘기는 안내(spec 7.4). 내 예매는 이 값으로 제목 아래 안내를 보여 준다.
 * - canceled: '예매를 취소했습니다. 60,000원이 환불됩니다.' amount는 취소한 예매의 금액(원)이다.
 *   payer는 선물받은 예매면 결제한 사람(그 예매의 giftedBy)의 닉네임이고, 있으면 '…결제한 {payer}님에게 60,000원이 환불됩니다.'다(R10).
 * - gifted: '{recipient}님에게 예매를 선물했습니다.' recipient는 선물 창에 입력한 받는 분 닉네임(NFC)이다(R10).
 */
export type ReservationsNotice =
  | { kind: 'canceled'; amount: number; payer: string | null }
  | { kind: 'gifted'; recipient: string };

/** 내 예매로 옮길 때 라우터 기록 state에 담는 값 */
export function reservationsNoticeState(notice: ReservationsNotice): { reservationsNotice: ReservationsNotice } {
  return { reservationsNotice: notice };
}

/** 라우터 기록 state가 예매를 취소하거나 선물하고 왔다는 표시면 그 안내, 아니면 null */
export function reservationsNoticeOf(state: unknown): ReservationsNotice | null {
  if (typeof state !== 'object' || state === null) return null;
  const notice = (state as { reservationsNotice?: unknown }).reservationsNotice;
  if (typeof notice !== 'object' || notice === null) return null;
  const { kind, amount, payer, recipient } = notice as Record<string, unknown>;
  if (kind === 'canceled' && typeof amount === 'number' && (payer === null || typeof payer === 'string')) {
    return { kind, amount, payer };
  }
  if (kind === 'gifted' && typeof recipient === 'string') return { kind, recipient };
  return null;
}

/** 작품 화면(회차 선택) 라우트 경로 */
export const WORK_PATH = '/works/:workId';

/** 작품 화면 주소에서 고른 날짜를 담는 쿼리 이름. 값은 한국 날짜 `2026-12-02`다(spec 7.11, 결정 0350). */
export const WORK_DATE_PARAM = 'date';

/** 작품 화면(회차 선택, 로그인 필요 없음, spec 7.11). date(한국 날짜 `2026-12-02`)를 주면 그 날짜를 고른 주소다. */
export function workPath(workId: number, date?: string): string {
  if (date === undefined) return `/works/${workId}`;
  return `/works/${workId}?${new URLSearchParams({ [WORK_DATE_PARAM]: date }).toString()}`;
}

/** 좌석 선택(로그인 필요) 라우트 경로 */
export const PERFORMANCE_PATH = '/performances/:performanceId';

/** 좌석 선택(로그인 필요) */
export function performancePath(performanceId: number): string {
  return `/performances/${performanceId}`;
}

/** 결제·예매 확인(로그인 필요) 라우트 경로 */
export const HOLD_PATH = '/holds/:holdId';

/** 결제·예매 확인(로그인 필요) */
export function holdPath(holdId: number): string {
  return `/holds/${holdId}`;
}

/**
 * 좌석 선택 화면이 결제 화면으로 보낼 때 라우터 기록 state에 담는 값.
 * 결제 화면의 '뒤로 가기'는 이 표시가 있을 때만 기록을 되돌린다(앞 기록이 그 좌석 선택 화면이다, spec 7.3).
 */
export const FROM_SEAT_SELECT_STATE = { fromSeatSelect: true } as const;

/** 라우터 기록 state가 좌석 선택 화면에서 왔다는 표시인지 */
export function isFromSeatSelect(state: unknown): boolean {
  return typeof state === 'object' && state !== null && (state as { fromSeatSelect?: unknown }).fromSeatSelect === true;
}

/**
 * 작품 화면의 시간 버튼이 좌석 선택 화면으로 보낼 때 라우터 기록 state에 담는 값.
 * 대기 표시의 '대기 취소'·'나가기'는 이 표시가 있을 때만 기록을 되돌려 작품 화면으로 간다(앞 기록이 그 작품 화면이다, spec 7.13).
 */
export const FROM_WORK_STATE = { fromWork: true } as const;

/** 라우터 기록 state가 작품 화면에서 왔다는 표시인지 */
export function isFromWork(state: unknown): boolean {
  return typeof state === 'object' && state !== null && (state as { fromWork?: unknown }).fromWork === true;
}

/** 직원 화면: 입장할 회차 고르기(로그인 필요, 직원만, spec 7.14) */
export const STAFF_PATH = '/staff';

/** 직원 화면: 입장 처리(로그인 필요, 직원만) 라우트 경로 */
export const STAFF_PERFORMANCE_PATH = '/staff/performances/:performanceId';

/** 직원 화면: 고른 회차의 입장 처리(spec 7.14) */
export function staffPerformancePath(performanceId: number): string {
  return `/staff/performances/${performanceId}`;
}
