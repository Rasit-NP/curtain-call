import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { aPaymentPreparation, aPaymentResult } from '../test/data';
import {
  confirmPaymentHandler,
  PAYMENT_CONFIRM_PATH,
  PAYMENTS_PATH,
  preparePaymentHandler,
  problem,
  type PaymentRequestRecord,
} from '../test/handlers';
import { server } from '../test/server';
import { ApiError } from './errors';
import { confirmPayment, preparePayment } from './payments';

describe('결제 준비 API', () => {
  it('POST /api/payments에 선점 번호를 명세 모양(holdId)으로 보내고 결제 준비 응답을 돌려준다', async () => {
    saveAccessToken('token-1');
    const prepared = aPaymentPreparation();
    const requests: PaymentRequestRecord[] = [];
    server.use(preparePaymentHandler(() => HttpResponse.json(prepared, { status: 201 }), requests));

    await expect(preparePayment(31)).resolves.toEqual(prepared);
    expect(requests.map((request) => request.body)).toEqual([{ holdId: 31 }]);
  });

  it('R5: Idempotency-Key 헤더를 보내지 않는다(멱등 키는 서버가 만든 주문 번호다)', async () => {
    saveAccessToken('token-1');
    const requests: PaymentRequestRecord[] = [];
    server.use(preparePaymentHandler(() => HttpResponse.json(aPaymentPreparation(), { status: 201 }), requests));

    await preparePayment(31);

    expect(requests[0].idempotencyKey).toBeNull();
  });

  it('R6: 저장된 토큰을 Bearer로 붙인다', async () => {
    saveAccessToken('token-1');
    let authorization: string | null = 'not-called';
    server.use(
      http.post(PAYMENTS_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json(aPaymentPreparation(), { status: 201 });
      }),
    );

    await preparePayment(31);

    expect(authorization).toBe('Bearer token-1');
  });

  it('오류 응답이면 code를 담은 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(preparePaymentHandler(() => problem(409, 'HOLD_EXPIRED')));

    await expect(preparePayment(31)).rejects.toEqual(new ApiError('HOLD_EXPIRED', 409));
  });
});

describe('결제 승인 API', () => {
  const request = { orderId: 'order-1234', paymentKey: 'fake_key-1', amount: 60000 };

  it('POST /api/payments/confirm에 주문 번호·결제 키·금액을 그대로 보내고 결제 결과를 돌려준다', async () => {
    saveAccessToken('token-1');
    const result = aPaymentResult();
    const requests: PaymentRequestRecord[] = [];
    server.use(confirmPaymentHandler(() => HttpResponse.json(result, { status: 201 }), requests));

    await expect(confirmPayment(request)).resolves.toEqual(result);
    expect(requests).toEqual([{ idempotencyKey: null, body: request }]);
  });

  it('R6: 저장된 토큰을 Bearer로 붙인다', async () => {
    saveAccessToken('token-1');
    let authorization: string | null = 'not-called';
    server.use(
      http.post(PAYMENT_CONFIRM_PATH, ({ request: received }) => {
        authorization = received.headers.get('Authorization');
        return HttpResponse.json(aPaymentResult(), { status: 201 });
      }),
    );

    await confirmPayment(request);

    expect(authorization).toBe('Bearer token-1');
  });

  it('본문에 code가 있는 502 PAYMENT_GATEWAY_ERROR는 응답 없음이 아니라 그 code로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(confirmPaymentHandler(() => problem(502, 'PAYMENT_GATEWAY_ERROR')));

    await expect(confirmPayment(request)).rejects.toEqual(new ApiError('PAYMENT_GATEWAY_ERROR', 502));
  });
});
