import { act, renderHook } from '@testing-library/react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { ApiError } from '../../api/errors';
import { checkQueue, joinQueue } from '../../api/queue';
import { saveAccessToken } from '../../auth/tokenStorage';
import { useQueue } from './useQueue';

// 401 AUTH_REQUIRED 뒤 다시 보낼지는 '요청을 보낸 뒤 다른 탭에서 다시 로그인해 토큰이 바뀌었는가'로만 정한다(결정 0640).
// 공통 처리(handleAuthRequired)가 같은 토큰을 지우는지에 기대지 않는지 보려고, API 함수를 흉내 내 공통 처리를 거치지 않는 401을 준다(토큰이 그대로 남는다).
vi.mock('../../api/queue', () => ({ joinQueue: vi.fn(), checkQueue: vi.fn() }));

const authRequired = () => new ApiError('AUTH_REQUIRED', 401);

afterEach(() => {
  vi.useRealTimers();
});

describe('useQueue: 401 AUTH_REQUIRED 뒤 다시 보내기', () => {
  it('R6·R12: 줄 서기가 401인데 토큰이 보낸 때와 같으면(다시 로그인하지 않음) 다시 보내지 않는다', async () => {
    saveAccessToken('token-1');
    vi.mocked(joinQueue).mockRejectedValue(authRequired());

    renderHook(() => useQueue('7', true, { onAdmitted: () => {} }));
    await act(async () => {});

    expect(joinQueue).toHaveBeenCalledTimes(1);
  });

  it('R6·R12: 순서 확인이 401인데 토큰이 보낸 때와 같으면 다시 확인하지 않는다', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
    saveAccessToken('token-1');
    vi.mocked(joinQueue).mockResolvedValue({ status: 'WAITING', ahead: 1 });
    vi.mocked(checkQueue).mockRejectedValue(authRequired());

    renderHook(() => useQueue('7', true, { onAdmitted: () => {} }));
    await act(() => vi.advanceTimersByTimeAsync(3000));
    await act(() => vi.advanceTimersByTimeAsync(10_000));

    expect(checkQueue).toHaveBeenCalledTimes(1);
  });

  it('R6·R12: 줄 서기가 401인데 그사이 토큰이 바뀌었으면(다른 탭에서 다시 로그인) 곧바로 다시 보낸다', async () => {
    saveAccessToken('token-1');
    vi.mocked(joinQueue)
      .mockImplementationOnce(async () => {
        saveAccessToken('token-2');
        throw authRequired();
      })
      .mockResolvedValue({ status: 'WAITING', ahead: 0 });

    const { result } = renderHook(() => useQueue('7', true, { onAdmitted: () => {} }));
    await act(async () => {});

    expect(joinQueue).toHaveBeenCalledTimes(2);
    expect(result.current.view).toEqual({ kind: 'waiting', ahead: 0, code: null });
  });
});
