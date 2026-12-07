import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { aCheckIn, aPerformance, ENTRY_CODE } from '../test/data';
import {
  CHECK_INS_PATH,
  checkInHandler,
  problem,
  problemWith,
  STAFF_PERFORMANCES_PATH,
  type CheckInRequestRecord,
} from '../test/handlers';
import { server } from '../test/server';
import { ApiError } from './errors';
import { alreadyCheckedInAtOf, checkIn, getCheckInPerformances, wrongPerformanceOf } from './staff';

describe('입장 처리할 회차 API', () => {
  it('R6: GET /api/staff/performances에 저장된 토큰을 Bearer로 붙여 회차를 받은 순서대로 돌려준다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    const performances = [aPerformance({ id: 2 }), aPerformance({ id: 1, startsAt: '2026-12-20T11:00:00Z' })];
    let authorization: string | null = 'not-called';
    server.use(
      http.get(STAFF_PERFORMANCES_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json(performances);
      }),
    );

    await expect(getCheckInPerformances()).resolves.toEqual(performances);
    expect(authorization).toBe('Bearer token-1');
  });

  it('R15: 직원이 아니면 403 FORBIDDEN을 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(http.get(STAFF_PERFORMANCES_PATH, () => problem(403, 'FORBIDDEN')));

    await expect(getCheckInPerformances()).rejects.toMatchObject({ status: 403, code: 'FORBIDDEN' });
  });
});

describe('입장 처리 API', () => {
  it('R15: QR 코드로 읽은 입장 코드를 본문 { entryCode }로 고른 회차에 보내고 CheckIn을 돌려준다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    const requests: CheckInRequestRecord[] = [];
    const result = aCheckIn();
    server.use(checkInHandler(() => HttpResponse.json(result), requests));

    await expect(checkIn('7', { entryCode: ENTRY_CODE })).resolves.toEqual(result);
    expect(requests).toEqual([{ performanceId: '7', authorization: 'Bearer token-1', body: { entryCode: ENTRY_CODE } }]);
  });

  it('R15: 예매번호는 본문 { reservationNumber }로 보낸다(입장 코드 항목은 없다)', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    const requests: CheckInRequestRecord[] = [];
    server.use(checkInHandler(() => HttpResponse.json(aCheckIn()), requests));

    await checkIn('7', { reservationNumber: '2026-1201-4839-2071' });

    expect(requests[0].body).toEqual({ reservationNumber: '2026-1201-4839-2071' });
  });

  it('회차 id는 경로 한 칸으로만 들어가도록 인코딩한다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    let performanceId: unknown = 'not-called';
    server.use(
      http.post(CHECK_INS_PATH, ({ params }) => {
        performanceId = params.performanceId;
        return problem(404, 'NOT_FOUND');
      }),
    );

    await expect(checkIn('1/../2', { entryCode: ENTRY_CODE })).rejects.toBeInstanceOf(ApiError);
    expect(performanceId).toBe('1/../2');
  });

  it('R15: 다른 회차의 표(409 WRONG_PERFORMANCE)면 덧붙임 항목 performance(표의 회차)에서 화면이 쓰는 일시·장소만 꺼낸다(검사한 값만 돌려준다)', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    const other = aPerformance({ id: 2, startsAt: '2026-12-21T10:30:00Z' });
    server.use(checkInHandler(() => problemWith(409, 'WRONG_PERFORMANCE', { performance: other })));

    const error = await checkIn('1', { entryCode: ENTRY_CODE }).catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 409, code: 'WRONG_PERFORMANCE' });
    expect(wrongPerformanceOf(error)).toStrictEqual({ startsAt: '2026-12-21T10:30:00Z', venue: other.venue });
    expect(alreadyCheckedInAtOf(error)).toBeNull();
  });

  it('R15: 이미 입장한 표(409 ALREADY_CHECKED_IN)면 덧붙임 항목 checkedInAt(먼저 입장한 시각)을 꺼낼 수 있다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(checkInHandler(() => problemWith(409, 'ALREADY_CHECKED_IN', { checkedInAt: '2026-12-20T09:32:00Z' })));

    const error = await checkIn('1', { entryCode: ENTRY_CODE }).catch((e: unknown) => e);

    expect(error).toMatchObject({ status: 409, code: 'ALREADY_CHECKED_IN' });
    expect(alreadyCheckedInAtOf(error)).toBe('2026-12-20T09:32:00Z');
    expect(wrongPerformanceOf(error)).toBeNull();
  });

  it.each([
    ['덧붙임 항목이 없음', {}],
    ['performance가 객체가 아님', { performance: 'x' }],
    ['performance에 필요한 값이 없음', { performance: { id: 2 } }],
    ['performance의 startsAt이 시각이 아님', { performance: { startsAt: 'tomorrow', venue: '대학로 커튼홀' } }],
    ['performance의 venue가 문자열이 아님', { performance: { startsAt: '2026-12-21T10:30:00Z', venue: 3 } }],
  ])('다른 회차의 거절이라도 %s이면 표의 회차를 꺼내지 않는다(null)', async (_, extra) => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(checkInHandler(() => problemWith(409, 'WRONG_PERFORMANCE', extra)));

    const error = await checkIn('1', { entryCode: ENTRY_CODE }).catch((e: unknown) => e);

    expect(wrongPerformanceOf(error)).toBeNull();
  });

  it.each([
    ['덧붙임 항목이 없음', {}],
    ['checkedInAt이 문자열이 아님', { checkedInAt: 5 }],
    ['checkedInAt이 시각이 아님', { checkedInAt: 'yesterday' }],
  ])('이미 입장한 거절이라도 %s이면 입장 시각을 꺼내지 않는다(null)', async (_, extra) => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(checkInHandler(() => problemWith(409, 'ALREADY_CHECKED_IN', extra)));

    const error = await checkIn('1', { entryCode: ENTRY_CODE }).catch((e: unknown) => e);

    expect(alreadyCheckedInAtOf(error)).toBeNull();
  });

  it('다른 code의 오류에서는 덧붙임 항목을 꺼내지 않는다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    // 다른 code에 같은 이름의 속성이 섞여 와도 쓰지 않는다.
    server.use(checkInHandler(() => problemWith(409, 'TICKET_CANCELED', { performance: aPerformance(), checkedInAt: '2026-12-20T09:32:00Z' })));

    const error = await checkIn('1', { entryCode: ENTRY_CODE }).catch((e: unknown) => e);

    expect(wrongPerformanceOf(error)).toBeNull();
    expect(alreadyCheckedInAtOf(error)).toBeNull();
    expect(wrongPerformanceOf(new Error('x'))).toBeNull();
  });
});
