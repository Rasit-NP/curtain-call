import { apiRequest } from './client';
import type { PaymentConfirmRequest, PaymentPreparation, PaymentResult } from './types';

/**
 * 결제 준비(POST /api/payments, spec 6.7). 결제창을 열기 전에 부른다. 서버가 선점·공연을 확인하고 새 주문(주문 번호·금액)을 만든다.
 * 다시 보내도 새 주문이 생길 뿐이라 안전하다(승인되는 주문은 하나, spec 2.4). 로그인이 필요해 토큰을 붙인다(R6).
 * Idempotency-Key 헤더는 보내지 않는다. 결제 승인의 멱등 키는 이 응답의 주문 번호다(spec 6.7.1).
 */
export function preparePayment(holdId: number): Promise<PaymentPreparation> {
  return apiRequest<PaymentPreparation>('/api/payments', { method: 'POST', body: { holdId }, auth: true });
}

/**
 * 결제 승인(POST /api/payments/confirm, spec 6.7). 결제창이 성공 주소로 돌려보낸 세 값을 그대로 보낸다.
 * 같은 주문 번호로 다시 보내면 서버가 처음 결과를 돌려주므로(R5, spec 6.7.1) 결과를 모를 때 화면이 같은 값으로 다시 보낸다.
 * 이 함수는 자동으로 다시 보내지 않는다.
 */
export function confirmPayment(request: PaymentConfirmRequest): Promise<PaymentResult> {
  return apiRequest<PaymentResult>('/api/payments/confirm', { method: 'POST', body: request, auth: true });
}
