import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { aReservation, aReservationDetail } from '../test/data';
import {
  cancelHandler,
  problem,
  RESERVATION_PATH,
  reservationDetailHandler,
  RESERVATIONS_PATH,
  type CancelRequestRecord,
} from '../test/handlers';
import { server } from '../test/server';
import { ApiError } from './errors';
import { cancelReservation, getMyReservations, getReservation } from './reservations';

describe('내 예매 API', () => {
  it('R6: GET /api/reservations에 저장된 토큰을 Bearer로 붙여 내 예매를 받은 순서대로 돌려준다', async () => {
    saveAccessToken('token-1');
    const reservations = [aReservation({ id: 2 }), aReservation({ id: 1 })];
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
    const detail = aReservationDetail({ id: 5, cancellation: 'ON_SITE' });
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
  it('R6: POST /api/reservations/{id}/cancel을 본문 없이 저장된 토큰을 Bearer로 붙여 보내고, 204면 성공으로 끝난다', async () => {
    saveAccessToken('token-1');
    const requests: CancelRequestRecord[] = [];
    let contentType: string | null = 'not-called';
    server.use(
      http.post('/api/reservations/:reservationId/cancel', ({ request }) => {
        contentType = request.headers.get('Content-Type');
      }),
      cancelHandler(undefined, requests),
    );

    await expect(cancelReservation(5)).resolves.toBeUndefined();
    expect(requests).toEqual([{ reservationId: '5', authorization: 'Bearer token-1', body: '' }]);
    expect(contentType).toBeNull();
  });

  it('오류 응답이면 code를 담은 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(cancelHandler(() => problem(409, 'PERFORMANCE_STARTED')));

    await expect(cancelReservation(5)).rejects.toEqual(new ApiError('PERFORMANCE_STARTED', 409));
  });
});
