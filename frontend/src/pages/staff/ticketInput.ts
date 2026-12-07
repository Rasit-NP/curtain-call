/** 입장 처리 화면이 받는 표의 모양(spec 6.18, 7.14). */

/** 예매번호의 숫자 수(YYYY-MMDD-NNNN-NNNN) */
export const RESERVATION_NUMBER_DIGITS = 16;

const ENTRY_CODE_PATTERN = /^CC1-[0-9A-F]{32}$/;

/** QR 코드에서 읽은 글자가 입장 코드 모양(CC1- + 16진수 대문자 32자)인지. 아니면 다른 QR 코드로 보고 요청하지 않는다(spec 7.14). */
export function isEntryCode(text: string): boolean {
  return ENTRY_CODE_PATTERN.test(text);
}

/**
 * 예매번호 칸에 친(붙여 넣은) 글자를 보여 줄 모양으로 바꾼다(spec 7.14, 결정 0725의 3번).
 * 숫자만 16자리까지 남기고 4·8·12자리 뒤에 하이픈을 넣는다. 4·8·12자리에서 친 하이픈은 남겨, 하이픈을 직접 치는 사람도 그대로 칠 수 있다.
 */
export function formatReservationNumber(typed: string): string {
  const digits = typed.replace(/\D/g, '').slice(0, RESERVATION_NUMBER_DIGITS);
  const groups = digits.match(/\d{1,4}/g) ?? [];
  const formatted = groups.join('-');
  const keepsHyphen = typed.endsWith('-') && digits.length > 0 && digits.length % 4 === 0 && digits.length < RESERVATION_NUMBER_DIGITS;
  return keepsHyphen ? `${formatted}-` : formatted;
}
