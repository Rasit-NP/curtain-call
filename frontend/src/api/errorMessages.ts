import type { ApiErrorCode } from './errors';

/** 사용자에게 보여 줄 안내 문구. docs/spec.md 7.6과 같게 유지한다. */
export const ERROR_MESSAGES: Record<ApiErrorCode, string> = {
  INVALID_INPUT: '입력한 내용을 확인해 주세요.',
  INVALID_CREDENTIALS: '아이디 또는 비밀번호가 올바르지 않습니다.',
  AUTH_REQUIRED: '로그인이 필요합니다.',
  PAYMENT_FAILED: '결제가 승인되지 않았습니다. 다시 시도해 주세요.',
  PAYMENT_GATEWAY_ERROR: '결제 서비스에서 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
  REFUND_FAILED: '환불이 처리되지 않아 예매를 취소하지 못했습니다. 다시 시도해 주세요.',
  NOT_FOUND: '요청한 정보를 찾을 수 없습니다.',
  SEAT_ALREADY_HELD: '이미 다른 고객이 선택한 좌석입니다. 다른 좌석을 선택해 주세요.',
  HOLD_LIMIT_EXCEEDED: '한 공연에서 최대 4석까지 예매할 수 있습니다.',
  HOLD_EXPIRED: '좌석 선점 시간(5분)이 지났습니다. 좌석을 다시 선택해 주세요.',
  PERFORMANCE_STARTED: '이미 시작된 공연이라 예매할 수 없습니다.',
  CANCEL_DEADLINE_PASSED: '공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다.',
  REGIFT_NOT_ALLOWED: '선물받은 예매는 다시 선물할 수 없습니다.',
  RESERVATION_CHANGED: '예매 내용이 바뀌었습니다. 좌석을 다시 확인해 주세요.',
  SPLIT_GIFT_NOT_ALLOWED: '이 예매는 결제 수단 때문에 좌석을 나눠 선물할 수 없어 예매 전체를 선물합니다.',
  RECIPIENT_NOT_FOUND: '이 닉네임의 회원을 찾을 수 없습니다.',
  GIFT_TO_SELF: '본인에게는 선물할 수 없습니다.',
  USERNAME_TAKEN: '이미 사용 중인 아이디입니다.',
  NICKNAME_TAKEN: '이미 사용 중인 닉네임입니다.',
  CONNECTION_LIMIT_EXCEEDED: '접속이 많아 실시간 좌석 반영을 잠시 쓸 수 없습니다.',
  ADMISSION_REQUIRED: '대기열을 거쳐 입장한 뒤 좌석을 선택해 주세요.',
  ADMISSION_EXPIRED: '입장 시간(5분)이 지났습니다. 다시 줄을 서 주세요.',
  QUEUE_UNAVAILABLE: '대기열에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
  FORBIDDEN: '이 계정으로는 이용할 수 없는 기능입니다.',
  TICKET_NOT_FOUND: '확인할 수 없는 표입니다.',
  TICKET_REPLACED: '예전 QR 코드입니다. 관객에게 앱에서 티켓을 다시 열어 달라고 해 주세요.',
  TICKET_CANCELED: '취소한 예매입니다.',
  WRONG_PERFORMANCE: '다른 회차의 표입니다.',
  CHECK_IN_CLOSED: '이 회차는 입장 시간이 아닙니다. 회차를 다시 골라 주세요.',
  ALREADY_CHECKED_IN: '이미 입장한 표입니다.',
  RESERVATION_CHECKED_IN: '입장한 예매는 취소하거나 선물할 수 없습니다.',
  INTERNAL_ERROR: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
  NO_RESPONSE: '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
};

export function errorMessage(code: ApiErrorCode): string {
  return ERROR_MESSAGES[code];
}

/**
 * 요청한 화면에 문구를 그릴 code인지. AUTH_REQUIRED는 공통 처리가 로그인 화면으로 보내며 그 화면에만 보여 주므로(spec 3.3·7.6),
 * 요청한 화면에는 그리지 않는다. 그리면 로그인 화면으로 가기 전에 잠깐 보이고, 화면 읽기 프로그램이 두 번 읽는다(결정 0132).
 */
export function isShownOnScreen(code: ApiErrorCode): boolean {
  return code !== 'AUTH_REQUIRED';
}
