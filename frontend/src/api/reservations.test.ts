import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { aMyReservation, aReservationDetail } from '../test/data';
import {
  cancelHandler,
  giftHandler,
  problem,
  RESERVATION_PATH,
  reservationDetailHandler,
  RESERVATIONS_PATH,
  type CancelRequestRecord,
  type GiftRequestRecord,
} from '../test/handlers';
import { server } from '../test/server';
import { ApiError } from './errors';
import { cancelReservation, getMyReservations, getReservation, giftReservation } from './reservations';

describe('내 예매 API', () => {
  it('R6: GET /api/reservations에 저장된 토큰을 Bearer로 붙여 내 예매를 받은 순서대로 돌려준다', async () => {
    saveAccessToken('token-1');
    // 선물받은 예매(R10)는 giftedBy에 보낸 사람의 닉네임이 있다(spec 6.8).
    const reservations = [aMyReservation({ id: 2, giftedBy: '커튼콜관객' }), aMyReservation({ id: 1, giftedBy: null, splittable: false })];
    let authorization: string | null = 'not-called';
    server.use(
      http.get(RESERVATIONS_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json(reservations);
      }),
    );

    await expect(getMyReservations()).resolves.toEqual(reservations);
    expect(authorization).toBe('Bearer token-1');
  });
});

describe('예매 상세 API', () => {
  it('R6: GET /api/reservations/{id}에 저장된 토큰을 Bearer로 붙여 예매 상세를 받은 그대로 돌려준다', async () => {
    saveAccessToken('token-1');
    const detail = aReservationDetail({ id: 5, cancellation: 'ON_SITE', giftedBy: '커튼콜관객', splittable: false });
    let authorization: string | null = 'not-called';
    server.use(
      http.get(RESERVATION_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json(detail);
      }),
    );

    await expect(getReservation('5')).resolves.toEqual(detail);
    expect(authorization).toBe('Bearer token-1');
  });

  it('예매 번호는 경로 한 칸으로만 들어가도록 인코딩한다', async () => {
    saveAccessToken('token-1');
    let reservationId: unknown = 'not-called';
    server.use(
      http.get(RESERVATION_PATH, ({ params }) => {
        reservationId = params.reservationId;
        return problem(400, 'INVALID_INPUT');
      }),
    );

    await expect(getReservation('5/cancel')).rejects.toEqual(new ApiError('INVALID_INPUT', 400));
    expect(reservationId).toBe('5/cancel');
  });

  it('없는 예매면 NOT_FOUND를 담은 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(reservationDetailHandler(aReservationDetail({ id: 5 })));

    await expect(getReservation('6')).rejects.toEqual(new ApiError('NOT_FOUND', 404));
  });
});

describe('예매 취소 API', () => {
  it('R6·R9: POST /api/reservations/{id}/cancel에 확인 창이 보여 준 좌석 { seatIds }를 JSON으로, 저장된 토큰을 Bearer로 붙여 보내고, 204면 성공으로 끝난다', async () => {
    saveAccessToken('token-1');
    const requests: CancelRequestRecord[] = [];
    let contentType: string | null = 'not-called';
    server.use(
      http.post('/api/reservations/:reservationId/cancel', ({ request }) => {
        contentType = request.headers.get('Content-Type');
      }),
      cancelHandler(undefined, requests),
    );

    await expect(cancelReservation(5, [101, 104])).resolves.toBeUndefined();
    expect(requests).toEqual([{ reservationId: '5', authorization: 'Bearer token-1', body: JSON.stringify({ seatIds: [101, 104] }) }]);
    expect(contentType).toBe('application/json');
  });

  it('R9: 취소 응답이 409 RESERVATION_CHANGED면 code를 담은 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(cancelHandler(() => problem(409, 'RESERVATION_CHANGED')));

    await expect(cancelReservation(5, [101])).rejects.toEqual(new ApiError('RESERVATION_CHANGED', 409));
  });

  it('오류 응답이면 code를 담은 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(cancelHandler(() => problem(409, 'PERFORMANCE_STARTED')));

    await expect(cancelReservation(5, [101])).rejects.toEqual(new ApiError('PERFORMANCE_STARTED', 409));
  });
});

describe('예매 선물 API', () => {
  it('R6·R10: POST /api/reservations/{id}/gift에 { recipientNickname, seatIds }를 JSON으로, 저장된 토큰을 Bearer로 붙여 보내고, 204면 성공으로 끝난다', async () => {
    saveAccessToken('token-1');
    const requests: GiftRequestRecord[] = [];
    server.use(giftHandler(undefined, requests));

    await expect(giftReservation(5, '봄날', [103, 104])).resolves.toBeUndefined();
    expect(requests).toEqual([
      {
        reservationId: '5',
        authorization: 'Bearer token-1',
        contentType: 'application/json',
        body: JSON.stringify({ recipientNickname: '봄날', seatIds: [103, 104] }),
      },
    ]);
  });

  it('받는 분 닉네임은 받은 그대로 보낸다(NFC로 바꾸는 것은 화면이 한다)', async () => {
    saveAccessToken('token-1');
    const requests: GiftRequestRecord[] = [];
    server.use(giftHandler(undefined, requests));

    await giftReservation(5, 'Bob', [101]);

    expect(JSON.parse(requests[0].body)).toEqual({ recipientNickname: 'Bob', seatIds: [101] });
  });

  it.each([
    [409, 'HOLD_LIMIT_EXCEEDED'],
    [409, 'PERFORMANCE_STARTED'],
    [404, 'NOT_FOUND'],
    [409, 'RESERVATION_CHANGED'],
    [409, 'SPLIT_GIFT_NOT_ALLOWED'],
  ] as const)('오류 응답(%i %s)이면 code를 담은 ApiError로 넘긴다', async (status, code) => {
    saveAccessToken('token-1');
    server.use(giftHandler(() => problem(status, code)));

    await expect(giftReservation(5, '봄날', [101])).rejects.toEqual(new ApiError(code, status));
  });

  it('응답이 없으면 NO_RESPONSE를 담은 ApiError로 넘기고 자동으로 다시 보내지 않는다', async () => {
    saveAccessToken('token-1');
    let count = 0;
    server.use(
      http.post('/api/reservations/:reservationId/gift', () => {
        count += 1;
        return HttpResponse.error();
      }),
    );

    await expect(giftReservation(5, '봄날', [101])).rejects.toEqual(new ApiError('NO_RESPONSE', null));
    expect(count).toBe(1);
  });
});
