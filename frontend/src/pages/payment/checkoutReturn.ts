import type { PaymentConfirmRequest } from '../../api/types';
import { holdPath } from '../../paths';

// 결제창(토스 결제창, 가짜 결제창)이 돌려보내는 주소(spec 7.1·7.3, 결정 0571의 1번).
// 결제 화면 주소에 ?payment=success 또는 ?payment=fail을 붙여 넘기고, 결제창이 그 뒤에 결과 값을 붙인다.

/** 결제창 결과를 담는 쿼리 이름 */
export const PAYMENT_RESULT_PARAM = 'payment';

/** 결제창에서 구매자가 취소하거나 창을 닫았을 때 실패 주소에 붙는 code(토스와 가짜 결제창이 같다) */
export const CHECKOUT_CANCELED_CODE = 'PAY_PROCESS_CANCELED';

/** 결제창이 돌아온 결과. 결과가 붙지 않은 주소면 null이다. */
export type CheckoutReturn =
  /** 성공 주소. confirm은 승인에 보낼 세 값이다. 하나라도 없으면 null이다(승인을 보내지 않는다). */
  | { kind: 'success'; confirm: PaymentConfirmRequest | null }
  /** 실패 주소. code는 결제창이 붙인 오류 코드(없으면 null)다. message는 보여 주지 않으므로 읽지 않는다(spec 7.3). */
  | { kind: 'fail'; code: string | null };

/** 결제 금액(양의 정수)으로 읽을 수 있는 글자 */
const AMOUNT = /^[1-9][0-9]*$/;

/** 주소의 쿼리(location.search)에서 결제창 결과를 읽는다. */
export function checkoutReturnOf(search: string): CheckoutReturn | null {
  const params = new URLSearchParams(joinAppendedQuery(search));
  const result = params.get(PAYMENT_RESULT_PARAM);
  if (result === 'fail') return { kind: 'fail', code: params.get('code') };
  if (result !== 'success') return null;
  const orderId = params.get('orderId');
  const paymentKey = params.get('paymentKey');
  const amount = params.get('amount');
  // 결제창은 언제나 세 값을 붙인다. 없거나 금액이 숫자가 아니면 주소를 손으로 고친 것이라 승인을 보내지 않는다.
  if (!orderId || !paymentKey || amount === null || !AMOUNT.test(amount)) return { kind: 'success', confirm: null };
  return { kind: 'success', confirm: { orderId, paymentKey, amount: Number(amount) } };
}

/**
 * 돌아올 주소에는 이미 쿼리(?payment=…)가 있다. 결제창이 결과 값을 '&'가 아니라 '?'로 이어 붙여도(…?payment=success?paymentKey=…) 읽도록
 * 첫 '?' 뒤의 '?'를 '&'로 바꾼다. 토스 문서는 쿼리가 있는 주소에 어떻게 붙이는지 적지 않았다(결정 0592).
 * 값 안의 '?'는 인코딩돼(%3F) 오므로 바뀌지 않는다.
 */
function joinAppendedQuery(search: string): string {
  const query = search.startsWith('?') ? search.slice(1) : search;
  return query.replaceAll('?', '&');
}

/** 결제창에 넘기는 돌아올 주소(이 사이트의 절대 주소). 결제창이 그 뒤에 결과 값을 붙인다. */
export function checkoutReturnUrls(holdId: number, origin: string): { successUrl: string; failUrl: string } {
  const base = `${origin}${holdPath(holdId)}`;
  return {
    successUrl: `${base}?${PAYMENT_RESULT_PARAM}=success`,
    failUrl: `${base}?${PAYMENT_RESULT_PARAM}=fail`,
  };
}

/** 돌아올 주소(절대 주소)에 결과 값을 붙여 앱 안의 경로(경로 + 쿼리)로 만든다. 가짜 결제창이 토스처럼 돌려보낼 때 쓴다. */
export function returnPathWith(url: string, values: Record<string, string>): string {
  const target = new URL(url);
  for (const [name, value] of Object.entries(values)) target.searchParams.set(name, value);
  return `${target.pathname}${target.search}`;
}
