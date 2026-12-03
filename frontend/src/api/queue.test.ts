import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { onAuthRequired } from '../auth/authRequired';
import { clearAccessToken, getAccessToken, saveAccessToken } from '../auth/tokenStorage';
import { problem, QUEUE_PATH, queueHandlers, queueStatus, type QueueRequestRecord } from '../test/handlers';
import { server, settleRequests } from '../test/server';
import { ApiError } from './errors';
import { apiRequest } from './client';
import { checkQueue, joinQueue, leaveQueueOnLeave } from './queue';

describe('대기열 API(spec 6.17)', () => {
  it('R6: 줄 서기는 POST, 순서 확인은 GET으로 그 공연의 대기열 경로에 저장된 토큰을 Bearer로 붙여 보내고 QueueStatus를 돌려준다', async () => {
    saveAccessToken('token-1');
    const requests: QueueRequestRecord[] = [];
    server.use(...queueHandlers({ join: [queueStatus('WAITING', 12)], check: [queueStatus('ADMITTED')] }, requests));

    await expect(joinQueue('7')).resolves.toEqual({ status: 'WAITING', ahead: 12 });
    await expect(checkQueue(7)).resolves.toEqual({ status: 'ADMITTED', ahead: 0 });

    expect(requests).toEqual([
      { method: 'POST', performanceId: '7', authorization: 'Bearer token-1' },
      { method: 'GET', performanceId: '7', authorization: 'Bearer token-1' },
    ]);
  });

  it('공연 번호는 경로 한 칸으로만 들어가게 인코딩한다', async () => {
    saveAccessToken('token-1');
    let path = '';
    server.use(
      http.post('/api/performances/*', ({ request }) => {
        path = new URL(request.url).pathname;
        return queueStatus('ADMITTED')();
      }),
    );

    await joinQueue('7/../1');

    expect(path).toBe('/api/performances/7%2F..%2F1/queue');
  });

  it('오류 응답이면 code를 담은 ApiError로 넘긴다', async () => {
    saveAccessToken('token-1');
    server.use(...queueHandlers({ check: [() => problem(503, 'QUEUE_UNAVAILABLE')] }));

    await expect(checkQueue('7')).rejects.toEqual(new ApiError('QUEUE_UNAVAILABLE', 503));
  });
});

describe('떠날 때의 대기열 나가기(spec 7.2·7.3·7.8)', () => {
  it('R6: DELETE를 저장된 토큰과 함께 페이지를 떠나도 끝나는 요청(keepalive)으로 보내고 응답을 기다리지 않는다', async () => {
    saveAccessToken('token-1');
    const fetchSpy = vi.spyOn(globalThis, 'fetch');
    const requests: QueueRequestRecord[] = [];
    server.use(...queueHandlers({}, requests));

    expect(leaveQueueOnLeave(7)).toBeUndefined();
    await settleRequests();

    expect(requests).toEqual([{ method: 'DELETE', performanceId: '7', authorization: 'Bearer token-1' }]);
    const request = fetchSpy.mock.calls[0][0] as Request;
    expect(request.keepalive).toBe(true);
  });

  it('실패해도(오류 응답, 응답 없음) 실패를 넘기지 않는다', async () => {
    saveAccessToken('token-1');
    const unhandled = vi.fn();
    process.on('unhandledRejection', unhandled);
    try {
      server.use(http.delete(QUEUE_PATH, () => problem(503, 'QUEUE_UNAVAILABLE')));
      leaveQueueOnLeave(7);
      await settleRequests();
      server.use(http.delete(QUEUE_PATH, () => HttpResponse.error()));
      leaveQueueOnLeave(7);
      await settleRequests();
      await new Promise((resolve) => setTimeout(resolve, 0));
    } finally {
      process.off('unhandledRejection', unhandled);
    }

    expect(unhandled).not.toHaveBeenCalled();
  });

  it('R6: 로그인이 만료돼 401 AUTH_REQUIRED면 저장된 토큰만 지우고 로그인 화면으로 보내는 공통 처리는 부르지 않는다(결정 0632)', async () => {
    saveAccessToken('token-1');
    const redirect = vi.fn();
    const stop = onAuthRequired(redirect);
    try {
      server.use(http.delete(QUEUE_PATH, () => problem(401, 'AUTH_REQUIRED')));

      leaveQueueOnLeave(7);
      await settleRequests();
      await new Promise((resolve) => setTimeout(resolve, 0));
    } finally {
      stop();
    }

    expect(getAccessToken()).toBeNull();
    expect(redirect).not.toHaveBeenCalled();
  });

  it('R6: 순서 확인의 401 AUTH_REQUIRED는 지금처럼 공통 처리로 로그인 화면에 보낸다', async () => {
    saveAccessToken('token-1');
    const redirect = vi.fn();
    const stop = onAuthRequired(redirect);
    try {
      server.use(...queueHandlers({ check: [() => problem(401, 'AUTH_REQUIRED')] }));

      await expect(checkQueue(7)).rejects.toEqual(new ApiError('AUTH_REQUIRED', 401));
    } finally {
      stop();
    }

    expect(getAccessToken()).toBeNull();
    expect(redirect).toHaveBeenCalledTimes(1);
  });

  it('R6: 나가기의 401로 토큰을 지운 뒤에도, 같은 토큰으로 이미 보낸 다른 요청의 401은 로그인 화면으로 보내는 공통 처리를 부른다(결정 0632)', async () => {
    saveAccessToken('token-1');
    const redirect = vi.fn();
    const stop = onAuthRequired(redirect);
    let answer!: () => void;
    const answered = new Promise<void>((resolve) => (answer = resolve));
    server.use(
      http.delete(QUEUE_PATH, () => problem(401, 'AUTH_REQUIRED')),
      http.get('/api/reservations', async () => {
        await answered;
        return problem(401, 'AUTH_REQUIRED');
      }),
    );
    try {
      const reservations = apiRequest('/api/reservations', { auth: true });
      leaveQueueOnLeave(7);
      await settleRequests();
      expect(getAccessToken()).toBeNull();
      expect(redirect).not.toHaveBeenCalled();

      answer();
      await expect(reservations).rejects.toEqual(new ApiError('AUTH_REQUIRED', 401));
    } finally {
      stop();
    }

    expect(redirect).toHaveBeenCalledTimes(1);
  });

  it('R6: 떠난 순간의 토큰을 넘기면 그사이 로그아웃해도 그 토큰으로 보낸다', async () => {
    clearAccessToken();
    const requests: QueueRequestRecord[] = [];
    server.use(...queueHandlers({}, requests));

    leaveQueueOnLeave(7, 'token-1');
    await settleRequests();

    expect(requests).toEqual([{ method: 'DELETE', performanceId: '7', authorization: 'Bearer token-1' }]);
  });

  it('R6: 줄 서기의 401은 토큰만 지우고 공통 처리는 부르지 않는다(로그인 화면으로 보낼지는 화면이 정한다)', async () => {
    saveAccessToken('token-1');
    const redirect = vi.fn();
    const stop = onAuthRequired(redirect);
    try {
      server.use(...queueHandlers({ join: [() => problem(401, 'AUTH_REQUIRED')] }));

      await expect(joinQueue(7)).rejects.toEqual(new ApiError('AUTH_REQUIRED', 401));
    } finally {
      stop();
    }

    expect(getAccessToken()).toBeNull();
    expect(redirect).not.toHaveBeenCalled();
  });

  it('저장된 토큰이 없으면(로그아웃 뒤, AUTH_REQUIRED) 보내지 않는다', async () => {
    clearAccessToken();
    // 핸들러를 두지 않는다. 요청을 보내면 '핸들러 없는 요청'으로 테스트가 실패한다.

    leaveQueueOnLeave(7);
    await settleRequests();
  });
});
