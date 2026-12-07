/** 루트 CLAUDE.md 'API 오류 코드' 표의 code. 백엔드와 같은 목록을 쓴다. */
export const ERROR_CODES = [
  'INVALID_INPUT',
  'GIFT_TO_SELF',
  'INVALID_CREDENTIALS',
  'AUTH_REQUIRED',
  'PAYMENT_FAILED',
  'PAYMENT_GATEWAY_ERROR',
  'REFUND_FAILED',
  'NOT_FOUND',
  'RECIPIENT_NOT_FOUND',
  'SEAT_ALREADY_HELD',
  'HOLD_LIMIT_EXCEEDED',
  'HOLD_EXPIRED',
  'PERFORMANCE_STARTED',
  'CANCEL_DEADLINE_PASSED',
  'REGIFT_NOT_ALLOWED',
  'RESERVATION_CHANGED',
  'SPLIT_GIFT_NOT_ALLOWED',
  'USERNAME_TAKEN',
  'NICKNAME_TAKEN',
  'ADMISSION_REQUIRED',
  'ADMISSION_EXPIRED',
  'INTERNAL_ERROR',
  'CONNECTION_LIMIT_EXCEEDED',
  'QUEUE_UNAVAILABLE',
  'FORBIDDEN',
  'TICKET_NOT_FOUND',
  'TICKET_REPLACED',
  'TICKET_CANCELED',
  'WRONG_PERFORMANCE',
  'CHECK_IN_CLOSED',
  'ALREADY_CHECKED_IN',
  'RESERVATION_CHECKED_IN',
] as const;

export type ErrorCode = (typeof ERROR_CODES)[number];

/**
 * 응답을 받지 못함(네트워크 오류, 10초 시간 초과, 본문에 code가 없는 502·503·504). 서버가 보내는 code가 아니라 프론트엔드에서만 쓴다.
 * 결제 화면은 이 값으로 '응답을 받지 못했으니 같은 멱등 키를 다시 쓴다'를 판단한다(spec 7.3, R5).
 */
export const NO_RESPONSE = 'NO_RESPONSE';

export type ApiErrorCode = ErrorCode | typeof NO_RESPONSE;

export function isErrorCode(value: unknown): value is ErrorCode {
  return typeof value === 'string' && (ERROR_CODES as readonly string[]).includes(value);
}

/**
 * API 요청 실패. 응답을 받았으면 status와 code가 있고, 받지 못했으면 status가 null이고 code가 NO_RESPONSE다.
 * 중간 서버가 준 code 없는 502·503·504도 code가 NO_RESPONSE이고, status는 받은 상태 그대로다(결정 0133).
 */
export class ApiError extends Error {
  readonly status: number | null;
  readonly code: ApiErrorCode;
  /**
   * 오류 응답 본문(ProblemDetail)이 JSON 객체였으면 그 값, 아니면(응답 없음 포함) null.
   * 덧붙임 항목(입장 처리의 performance·checkedInAt, spec 6.18)을 읽을 때 쓴다. 값의 모양은 읽는 쪽이 검사한다.
   * 열거되지 않는 속성이라 오류를 비교할 때(status·code로 같은 오류인지)는 보지 않는다.
   */
  declare readonly problem: Readonly<Record<string, unknown>> | null;

  constructor(code: ApiErrorCode, status: number | null, options?: ErrorOptions & { problem?: Record<string, unknown> | null }) {
    super(status === null ? code : `${status} ${code}`, options);
    this.name = 'ApiError';
    this.code = code;
    this.status = status;
    Object.defineProperty(this, 'problem', { value: options?.problem ?? null, enumerable: false });
  }
}
