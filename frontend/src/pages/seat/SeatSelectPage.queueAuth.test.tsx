import { act, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { problem, queueStatus, type QueueResponses } from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import { detailResponse, detailSequence, page, queueServer, SEAT_PAGE_PATH } from '../../test/seatPage';

// 좌석 선택 화면의 줄 서기·순서 확인이 401 AUTH_REQUIRED를 받은 뒤 다시 보낼지는 '보낸 때와 지금의 토큰'으로만 정한다(결정 0640·0645).
// 공통 처리(handleAuthRequired)가 같은 토큰을 지우지 않게 바뀌어도 401마다 거듭 보내지 않는지 보려고, 이 파일에서만 공통 처리를 아무것도 하지 않게 흉내 낸다.
// API는 MSW로 흉내 낸다(queueServer). 3초 간격은 가짜 타이머로 본다(결정 0461, 가짜 타이머 동안은 waitFor를 쓰지 않는다).
vi.mock('../../auth/authRequired', async (importOriginal) => ({
  ...(await importOriginal<typeof import('../../auth/authRequired')>()),
  handleAuthRequired: vi.fn(),
}));

function open(queue: QueueResponses) {
  saveAccessToken('token-1');
  detailSequence(detailResponse());
  const requests = queueServer(queue);
  const rendered = renderApp(SEAT_PAGE_PATH);
  return { ...rendered, queue: requests };
}

describe('좌석 선택 화면: 공통 처리가 토큰을 지우지 않는 401(R6·R12)', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('R6·R12: 줄 서기가 401인데 토큰이 보낸 때와 같으면 다시 보내지 않고 좌석 선택 화면에 머문다', async () => {
    const { router, queue } = open({ join: [() => problem(401, 'AUTH_REQUIRED')] });
    await act(() => vi.advanceTimersByTimeAsync(0));
    expect(queue.count('POST')).toBe(1);

    await act(() => vi.advanceTimersByTimeAsync(10_000));

    expect(queue.count('POST')).toBe(1);
    expect(getAccessToken()).toBe('token-1');
    expect(router.state.location.pathname).toBe(SEAT_PAGE_PATH);
    expect(page().getByText('불러오는 중입니다.')).toBeInTheDocument();
  });

  it('R6·R12: 순서 확인이 401인데 토큰이 보낸 때와 같으면 다시 확인하지 않는다', async () => {
    const { router, queue } = open({ join: [queueStatus('WAITING', 1)], check: [() => problem(401, 'AUTH_REQUIRED')] });
    await act(() => vi.advanceTimersByTimeAsync(0));
    await act(() => vi.advanceTimersByTimeAsync(3000));
    expect(queue.count('GET')).toBe(1);

    await act(() => vi.advanceTimersByTimeAsync(10_000));

    expect(queue.count('GET')).toBe(1);
    expect(router.state.location.pathname).toBe(SEAT_PAGE_PATH);
    expect(screen.queryByRole('heading', { level: 1, name: '로그인' })).not.toBeInTheDocument();
  });
});
