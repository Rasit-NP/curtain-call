import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { clearAccessToken, getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { FROM_WORK_STATE } from '../../paths';
import { aHold, aWork, aWorkPerformance } from '../../test/data';
import { liveEventSource, openEventSources } from '../../test/eventSource';
import { holdHandler as holdQueryHandler, problem, queueStatus, worksHandler, type QueueResponses } from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import {
  detailResponse,
  detailSequence,
  expectSummary,
  gate,
  holdHandler,
  page,
  queueServer,
  SEAT_PAGE_PATH,
  seat,
  submitButton,
} from '../../test/seatPage';
import { server, settleRequests } from '../../test/server';

// 좌석 선택 화면의 대기열과 입장(R12·R13, spec 7.2 '대기열과 입장', 7.13 대기 표시, 결정 0610·0614·0630).
// 대기열(6.17)은 queueServer로 흉내 내고, 순서 확인의 3초 간격은 가짜 타이머로 본다(결정 0461과 같은 방법).

const WAITING = '입장을 기다리고 있습니다';
const GUIDE = '입장 후 5분 안에 좌석을 선택해 주세요.';
const DROPPED = '오래 응답이 없어 줄에서 빠졌습니다.';
const MESSAGE = {
  PERFORMANCE_STARTED: '이미 시작된 공연이라 예매할 수 없습니다.',
  NOT_FOUND: '요청한 정보를 찾을 수 없습니다.',
  QUEUE_UNAVAILABLE: '대기열에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
  INTERNAL_ERROR: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
  NO_RESPONSE: '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
  ADMISSION_EXPIRED: '입장 시간(5분)이 지났습니다. 다시 줄을 서 주세요.',
  ADMISSION_REQUIRED: '대기열을 거쳐 입장한 뒤 좌석을 선택해 주세요.',
};
const SEAT_PATH = SEAT_PAGE_PATH;
const WORK_PATH = '/works/3';

type Respond = () => Response | Promise<Response>;

const waiting = (ahead: number) => queueStatus('WAITING', ahead);
const admitted = queueStatus('ADMITTED');
const noResponse: Respond = () => HttpResponse.error();
const failures: Array<[string, Respond, string]> = [
  ['503 QUEUE_UNAVAILABLE', () => problem(503, 'QUEUE_UNAVAILABLE'), MESSAGE.QUEUE_UNAVAILABLE],
  ['응답 없음', noResponse, MESSAGE.NO_RESPONSE],
  ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
];

beforeEach(() => {
  server.use(worksHandler([aWork({ id: 3, performances: [aWorkPerformance({ id: 7 })] })]));
});

function useFakeTimers() {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
}

/** 가짜 타이머를 ms만큼 앞당긴다. 그 사이의 요청 응답과 화면 갱신도 처리한다. */
async function advance(ms: number) {
  await act(() => vi.advanceTimersByTimeAsync(ms));
}

/**
 * 토큰을 저장하고 좌석 선택 화면을 연다. 대기열은 queue로, 공연 상세는 details로 차례로 응답한다.
 * 화면을 연 뒤 기다리지 않는다(가짜 타이머로 여는 테스트가 있다).
 */
function open(queue: QueueResponses, details: Respond[] = [detailResponse()], entries: Parameters<typeof renderApp>[0] = SEAT_PATH, options: Parameters<typeof renderApp>[1] = {}) {
  saveAccessToken('token-1');
  const calls = detailSequence(...details);
  const requests = queueServer(queue);
  const rendered = renderApp(entries, options);
  return { ...rendered, calls, queue: requests };
}

/** 대기 표시(role="status") */
function waitingDisplay() {
  return within(page().getByText(WAITING).closest('[role="status"]') as HTMLElement);
}

function seatGroup() {
  return page().queryByRole('group', { name: '좌석' });
}

function header() {
  return within(screen.getByRole('banner'));
}

describe('좌석 선택 화면: 들어올 때 줄 서기(R12·R13)', () => {
  it('R13: 공연 상세를 받은 뒤 줄을 서고, 응답 전에는 배치도 자리에 "불러오는 중입니다."를, ADMITTED면 대기 표시 없이 배치도와 입장 안내 줄을 보여 주고 좌석 알림에 연결한다', async () => {
    const joined = gate();
    const { queue } = open({ join: [async () => (await joined.opened, admitted())] });

    await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' });
    await waitFor(() => expect(queue.requests).toEqual([{ method: 'POST', performanceId: '7', authorization: 'Bearer token-1' }]));
    expect(page().getByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(seatGroup()).not.toBeInTheDocument();
    expect(page().queryByText(GUIDE)).not.toBeInTheDocument();
    expect(openEventSources()).toHaveLength(0);

    joined.open();

    await page().findByRole('button', { name: 'A1 선택 가능' });
    expect(page().getByText(GUIDE)).toBeInTheDocument();
    expect(page().queryByText(WAITING)).not.toBeInTheDocument();
    expect(page().queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
    await waitFor(() => expect(openEventSources()).toHaveLength(1));
  });

  it('R13: 줄 서기가 WAITING이면 배치도·요약·입장 안내 줄 대신 대기 표시를 보여 주고 좌석 알림에 연결하지 않는다', async () => {
    open({ join: [waiting(3)], check: [waiting(3)] });

    await page().findByText(WAITING);
    expect(page().getByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(seatGroup()).not.toBeInTheDocument();
    expect(page().queryByText(/^합계 /)).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '좌석 선택 완료' })).not.toBeInTheDocument();
    expect(page().queryByText(GUIDE)).not.toBeInTheDocument();
    expect(openEventSources()).toHaveLength(0);
  });

  it.each([
    ['404 NOT_FOUND', () => problem(404, 'NOT_FOUND'), MESSAGE.NOT_FOUND],
    ['409 PERFORMANCE_STARTED', () => problem(409, 'PERFORMANCE_STARTED'), MESSAGE.PERFORMANCE_STARTED],
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
  ])('공연 상세가 %s면 줄을 서지 않는다', async (_, respond, message) => {
    const { queue } = open({}, [respond]);

    expect(await page().findByRole('alert')).toHaveTextContent(message);
    await act(async () => {});
    expect(queue.requests).toEqual([]);
  });

  it('R12: 좌석이 하나도 없는 공연은 줄을 서지 않는다', async () => {
    const { queue } = open({}, [detailResponse({ seats: [] })]);

    await page().findByText('좌석 정보가 없습니다.');
    expect(queue.requests).toEqual([]);
  });

  it('R7: 줄 서기가 409 PERFORMANCE_STARTED면 시작한 공연 안내와 "공연 목록" 링크를 보여 주고 좌석은 보여 주지 않는다', async () => {
    const { router, user } = open({ join: [() => problem(409, 'PERFORMANCE_STARTED')] });

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PERFORMANCE_STARTED);
    expect(seatGroup()).not.toBeInTheDocument();
    expect(page().queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
    expect(openEventSources()).toHaveLength(0);

    await user.click(page().getByRole('link', { name: '공연 목록' }));
    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
  });

  it('R12: 줄 서기가 404 NOT_FOUND면 공연 상세의 404처럼 안내 문구와 "공연 목록" 링크를 보여 준다(결정 0630)', async () => {
    open({ join: [() => problem(404, 'NOT_FOUND')] });

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(page().getByRole('link', { name: '공연 목록' })).toBeInTheDocument();
    expect(seatGroup()).not.toBeInTheDocument();
  });

  it.each(failures)('줄 서기가 %s면 배치도 자리에 문구를 보여 주고 3초 뒤 다시 줄을 선다', async (_, respond, message) => {
    useFakeTimers();
    const { queue } = open({ join: [respond, admitted] });
    await advance(0);

    expect(page().getByRole('alert')).toHaveTextContent(message);
    expect(seatGroup()).not.toBeInTheDocument();
    expect(queue.count('POST')).toBe(1);
    await advance(2999);
    expect(queue.count('POST')).toBe(1);

    await advance(1);

    expect(queue.count('POST')).toBe(2);
    expect(seat('A1 선택 가능')).toBeInTheDocument();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });

  it('R12: 줄 서기가 실패해 다시 보내기를 기다리는 동안 문구 아래에 "나가기"를 두고, 누르면 나가기를 보내고 공연 목록으로 간다(결정 0632)', async () => {
    const { router, user, queue } = open({ join: [() => problem(503, 'QUEUE_UNAVAILABLE')] });
    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.QUEUE_UNAVAILABLE);

    await user.click(page().getByRole('button', { name: '나가기' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    // 줄 서기가 503이어도 서버는 처리했을 수 있어(결정 0620의 7번) 떠날 때 나가기를 보낸다.
    await waitFor(() => expect(queue.count('DELETE')).toBe(1));
    expect(queue.requests.find((request) => request.method === 'DELETE')).toMatchObject({ performanceId: '7', authorization: 'Bearer token-1' });
  });

  it('R12: 줄 서기 응답을 기다리는 동안("불러오는 중입니다.")에는 "나가기"가 없다', async () => {
    const joined = gate();
    open({ join: [async () => (await joined.opened, admitted())] });

    await page().findByText('불러오는 중입니다.');
    expect(page().queryByRole('button', { name: '나가기' })).not.toBeInTheDocument();
    joined.open();
    await page().findByText(GUIDE);
  });

  it('R6: 줄 서기가 401 AUTH_REQUIRED면 공통 처리로 로그인 화면에 간다(다시 보내지 않는다)', async () => {
    const { router, queue } = open({ join: [() => problem(401, 'AUTH_REQUIRED')] });

    await screen.findByRole('heading', { level: 1, name: '로그인' });
    expect(router.state.location.pathname).toBe('/login');
    expect(getAccessToken()).toBeNull();
    expect(queue.count('POST')).toBe(1);
  });

  it('R6·R12: 줄 서기가 401 AUTH_REQUIRED인데 그사이 다른 탭에서 로그아웃했으면(토큰 없음) 로그인 화면으로 간다("불러오는 중입니다."에 멈추지 않는다, 결정 0645)', async () => {
    // 응답이 오기 전에 다른 탭이 토큰을 지운 것을 흉내 낸다. 보낸 토큰과 지금 토큰(없음)이 달라 공통 처리는 아무것도 하지 않는다(결정 0043).
    const { router, queue } = open({ join: [() => (clearAccessToken(), problem(401, 'AUTH_REQUIRED'))] });

    await screen.findByRole('heading', { level: 1, name: '로그인' });
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByText('로그인이 필요합니다.')).toBeInTheDocument();
    expect(queue.count('POST')).toBe(1);
  });

  it('R6·R12: 줄 서기가 401 AUTH_REQUIRED인데 그사이 다른 탭에서 다시 로그인했으면 새 로그인으로 곧바로 다시 줄을 선다("불러오는 중입니다."에 멈추지 않는다, 결정 0640)', async () => {
    // 응답이 오기 전에 다른 탭이 새 토큰을 저장한 것을 흉내 낸다. 보낸 토큰과 지금 토큰이 달라 공통 처리는 아무것도 하지 않는다(결정 0043).
    const { router, queue } = open({ join: [() => (saveAccessToken('token-2'), problem(401, 'AUTH_REQUIRED')), admitted] });

    expect(await page().findByText(GUIDE)).toBeInTheDocument();
    expect(seat('A1 선택 가능')).toBeInTheDocument();
    expect(queue.requests.filter((request) => request.method === 'POST').map((request) => request.authorization)).toEqual([
      'Bearer token-1',
      'Bearer token-2',
    ]);
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(getAccessToken()).toBe('token-2');
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });
});

describe('대기 표시(7.13)', () => {
  it('R12: 내 앞 사람이 있으면 "입장을 기다리고 있습니다", "내 앞에 1,204명"(쉼표), "차례가 되면 좌석 선택 화면이 열립니다."를 한 status로 보여 주고 아래에 "대기 취소"를 둔다', async () => {
    open({ join: [waiting(1204)], check: [waiting(1204)] });

    await page().findByText(WAITING);
    const display = waitingDisplay();
    expect(display.getByText('내 앞에 1,204명')).toBeInTheDocument();
    expect(display.getByText('차례가 되면 좌석 선택 화면이 열립니다.')).toBeInTheDocument();
    expect(page().getByRole('button', { name: '대기 취소' })).toBeInTheDocument();
    expect(page().queryByText('다음 차례입니다')).not.toBeInTheDocument();
  });

  it('R12: 내 앞 사람이 0명이면 "다음 차례입니다"와 "앞사람이 좌석 선택을 마치면 바로 입장합니다."를 보여 준다', async () => {
    open({ join: [waiting(0)], check: [waiting(0)] });

    await page().findByText(WAITING);
    const display = waitingDisplay();
    expect(display.getByText('다음 차례입니다')).toBeInTheDocument();
    expect(display.getByText('앞사람이 좌석 선택을 마치면 바로 입장합니다.')).toBeInTheDocument();
    expect(page().queryByText(/^내 앞에/)).not.toBeInTheDocument();
  });

  it('R12: 순서 확인은 앞 응답을 받은 뒤 3초마다 보내고(겹쳐 보내지 않음), WAITING이면 내 앞 사람 수로 표시를 바꾼다', async () => {
    useFakeTimers();
    const slow = gate();
    const { queue } = open({ join: [waiting(5)], check: [async () => (await slow.opened, waiting(3)()), waiting(0)] });
    await advance(0);
    expect(waitingDisplay().getByText('내 앞에 5명')).toBeInTheDocument();
    expect(queue.count('GET')).toBe(0);

    await advance(2999);
    expect(queue.count('GET')).toBe(0);
    await advance(1);
    expect(queue.count('GET')).toBe(1);
    // 응답이 오지 않는 동안에는 더 보내지 않는다(시간 제한 10초 안).
    await advance(9000);
    expect(queue.count('GET')).toBe(1);

    slow.open();
    await advance(0);
    expect(waitingDisplay().getByText('내 앞에 3명')).toBeInTheDocument();
    await advance(2999);
    expect(queue.count('GET')).toBe(1);
    await advance(1);

    expect(queue.count('GET')).toBe(2);
    expect(waitingDisplay().getByText('다음 차례입니다')).toBeInTheDocument();
    expect(queue.requests.every((request) => request.authorization === 'Bearer token-1')).toBe(true);
  });

  it('R12: 탭이 다시 보이면 3초를 기다리지 않고 바로 확인한다(확인 중이면 더 보내지 않는다)', async () => {
    useFakeTimers();
    const slow = gate();
    const { queue } = open({ join: [waiting(2)], check: [async () => (await slow.opened, waiting(1)()), waiting(1)] });
    await advance(0);
    await advance(1000);
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');

    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await advance(0);
    expect(queue.count('GET')).toBe(1);
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await advance(0);

    expect(queue.count('GET')).toBe(1);
    slow.open();
    await advance(0);
    expect(waitingDisplay().getByText('내 앞에 1명')).toBeInTheDocument();
  });

  it('R12: 탭이 숨겨질 때는 바로 확인하지 않는다', async () => {
    useFakeTimers();
    const { queue } = open({ join: [waiting(2)], check: [waiting(1)] });
    await advance(0);
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');

    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    await advance(0);

    expect(queue.count('GET')).toBe(0);
  });

  it('R12·R11: 순서 확인이 ADMITTED면 로딩 문구 없이 공연 상세를 다시 불러온 뒤 배치도와 입장 안내 줄을 보여 주고 좌석 알림에 연결하며 확인을 멈춘다', async () => {
    useFakeTimers();
    const reload = gate();
    const { calls, queue } = open(
      { join: [waiting(1)], check: [admitted] },
      [detailResponse(), async () => (await reload.opened, detailResponse()())],
    );
    await advance(0);
    expect(calls.count).toBe(1);

    await advance(3000);

    expect(calls.count).toBe(2);
    expect(page().getByText(WAITING)).toBeInTheDocument();
    expect(page().queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
    expect(openEventSources()).toHaveLength(0);
    reload.open();
    await advance(0);
    expect(seat('A1 선택 가능')).toBeInTheDocument();
    expect(page().getByText(GUIDE)).toBeInTheDocument();
    expect(page().queryByText(WAITING)).not.toBeInTheDocument();
    expect(openEventSources()).toHaveLength(1);
    await advance(9000);
    expect(queue.count('GET')).toBe(1);
  });

  it('R12: 입장한 뒤 다시 불러온 공연 상세가 그 밖의 오류면 처음 불러온 좌석으로 배치도를 열고 좌석 알림에 연결해 맞춘다(결정 0630)', async () => {
    useFakeTimers();
    const { calls } = open(
      { join: [waiting(1)], check: [admitted] },
      [detailResponse(), () => problem(500, 'INTERNAL_ERROR'), detailResponse()],
    );
    await advance(0);

    await advance(3000);

    expect(calls.count).toBe(2);
    expect(seat('A1 선택 가능')).toBeInTheDocument();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    act(() => liveEventSource().open());
    await advance(0);
    expect(calls.count).toBe(3);
  });

  it('R7: 입장한 뒤 다시 불러온 공연 상세가 409 PERFORMANCE_STARTED면 시작한 공연으로 막는다', async () => {
    useFakeTimers();
    open({ join: [waiting(1)], check: [admitted] }, [detailResponse(), () => problem(409, 'PERFORMANCE_STARTED')]);
    await advance(0);

    await advance(3000);

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.PERFORMANCE_STARTED);
    expect(seat('A1 선택 불가')).toBeDisabled();
    expect(openEventSources()).toHaveLength(0);
  });

  it('R12: 순서 확인이 404면 확인을 멈추고 "오래 응답이 없어 줄에서 빠졌습니다."와 "다시 줄 서기"·"나가기"를 보여 주며, "다시 줄 서기"는 줄 서기를 보낸다', async () => {
    useFakeTimers();
    const { queue } = open({ join: [waiting(1), waiting(4)], check: [() => problem(404, 'NOT_FOUND'), waiting(4)] });
    await advance(0);

    await advance(3000);

    expect(page().getByRole('status')).toHaveTextContent(DROPPED);
    expect(page().queryByText(WAITING)).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '대기 취소' })).not.toBeInTheDocument();
    expect(page().getByRole('button', { name: '나가기' })).toBeInTheDocument();
    await advance(9000);
    expect(queue.count('GET')).toBe(1);

    fireEvent.click(page().getByRole('button', { name: '다시 줄 서기' }));
    await advance(0);

    expect(queue.count('POST')).toBe(2);
    expect(waitingDisplay().getByText('내 앞에 4명')).toBeInTheDocument();
    expect(page().queryByText(DROPPED)).not.toBeInTheDocument();
    await advance(3000);
    expect(queue.count('GET')).toBe(2);
  });

  it('R7: 순서 확인이 409 PERFORMANCE_STARTED면 확인을 멈추고 대기 표시와 "대기 취소"를 지운 뒤 시작한 공연 안내와 "공연 목록" 링크를 보여 준다', async () => {
    useFakeTimers();
    const { queue } = open({ join: [waiting(1)], check: [() => problem(409, 'PERFORMANCE_STARTED')] });
    await advance(0);

    await advance(3000);

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.PERFORMANCE_STARTED);
    expect(page().getByRole('link', { name: '공연 목록' })).toBeInTheDocument();
    expect(page().queryByText(WAITING)).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '대기 취소' })).not.toBeInTheDocument();
    expect(page().getByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    await advance(9000);
    expect(queue.count('GET')).toBe(1);
  });

  it.each(failures)('순서 확인이 %s면 대기 표시를 두고 그 아래에 문구를 보여 준 뒤 3초 뒤 다시 확인하고, 확인이 되면 문구를 지운다', async (_, respond, message) => {
    useFakeTimers();
    const { queue } = open({ join: [waiting(2)], check: [respond, waiting(1)] });
    await advance(0);

    await advance(3000);

    expect(page().getByRole('alert')).toHaveTextContent(message);
    expect(waitingDisplay().getByText('내 앞에 2명')).toBeInTheDocument();
    expect(page().getByRole('button', { name: '대기 취소' })).toBeInTheDocument();
    await advance(3000);
    expect(queue.count('GET')).toBe(2);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(waitingDisplay().getByText('내 앞에 1명')).toBeInTheDocument();
  });

  it('R6: 순서 확인이 401 AUTH_REQUIRED면 공통 처리로 로그인 화면에 가고, 나가기는 보내지 않는다(토큰이 없음)', async () => {
    useFakeTimers();
    const { router, queue } = open({ join: [waiting(1)], check: [() => problem(401, 'AUTH_REQUIRED')] });
    await advance(0);

    await advance(3000);
    await advance(0);

    expect(router.state.location.pathname).toBe('/login');
    expect(queue.count('DELETE')).toBe(0);
    expect(queue.count('GET')).toBe(1);
  });

  it('R6·R12: 순서 확인이 401 AUTH_REQUIRED인데 그사이 다른 탭에서 로그아웃했으면(토큰 없음) 로그인 화면으로 간다(대기 표시가 멈추지 않는다, 결정 0645)', async () => {
    useFakeTimers();
    const { router, queue } = open({ join: [waiting(1)], check: [() => (clearAccessToken(), problem(401, 'AUTH_REQUIRED'))] });
    await advance(0);

    await advance(3000);
    await advance(0);

    expect(router.state.location.pathname).toBe('/login');
    expect(queue.count('GET')).toBe(1);
  });

  it('R6·R12: 순서 확인이 401 AUTH_REQUIRED인데 그사이 다른 탭에서 다시 로그인했으면 새 로그인으로 곧바로 다시 확인하고 대기 표시를 이어 간다(결정 0640)', async () => {
    useFakeTimers();
    const { router, queue } = open({
      join: [waiting(1)],
      check: [() => (saveAccessToken('token-2'), problem(401, 'AUTH_REQUIRED')), waiting(0)],
    });
    await advance(0);

    await advance(3000);
    await advance(0);

    expect(queue.requests.filter((request) => request.method === 'GET').map((request) => request.authorization)).toEqual([
      'Bearer token-1',
      'Bearer token-2',
    ]);
    expect(waitingDisplay().getByText('다음 차례입니다')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    // 그 뒤로도 3초마다 확인한다.
    await advance(3000);
    expect(queue.count('GET')).toBe(3);
  });

  it('R6: 기다리는 중의 순서 확인 응답 전에 공연 목록으로 떠났는데 그 확인이 401 AUTH_REQUIRED면 공연 목록에 그대로 있고 로그인만 지운다(다시 확인하지 않는다, 결정 0634)', async () => {
    useFakeTimers();
    const checked = gate();
    const { router, queue } = open({
      join: [waiting(1)],
      check: [async () => (await checked.opened, problem(401, 'AUTH_REQUIRED'))],
    });
    await advance(0);
    await advance(3000);
    expect(queue.count('GET')).toBe(1);

    fireEvent.click(header().getByRole('link', { name: '커튼콜' }));
    await advance(0);
    expect(screen.getByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    checked.open();
    await advance(0);

    expect(getAccessToken()).toBeNull();
    expect(router.state.location.pathname).toBe('/');
    expect(screen.getByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    await advance(3000);
    expect(queue.count('GET')).toBe(1);
  });

  it('R12: "대기 취소"는 나가기를 보내고(응답을 기다리지 않음) 작품 화면에서 왔으면 뒤로가기로 작품 화면에 돌아간다', async () => {
    const leaving = gate();
    const { router, user, queue } = open(
      { join: [waiting(1)], check: [waiting(1)], leave: [async () => (await leaving.opened, new HttpResponse(null, { status: 204 }))] },
      [detailResponse()],
      [WORK_PATH, { pathname: SEAT_PATH, state: FROM_WORK_STATE }],
    );
    await page().findByText(WAITING);

    await user.click(page().getByRole('button', { name: '대기 취소' }));

    await screen.findByRole('heading', { level: 1, name: '회차 선택' });
    expect(router.state.location.pathname).toBe(WORK_PATH);
    expect(router.state.historyAction).toBe('POP');
    expect(queue.requests.filter((request) => request.method === 'DELETE')).toEqual([
      { method: 'DELETE', performanceId: '7', authorization: 'Bearer token-1' },
    ]);
    leaving.open();
  });

  it('R12: "대기 취소"는 작품 화면에서 오지 않았으면 공연 목록으로 간다', async () => {
    const { router, user, queue } = open({ join: [waiting(1)], check: [waiting(1)] });
    await page().findByText(WAITING);

    await user.click(page().getByRole('button', { name: '대기 취소' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(queue.count('DELETE')).toBe(1);
  });

  it('R12: 줄에서 빠진 뒤의 "나가기"는 "대기 취소"처럼 작품 화면에서 왔으면 작품 화면으로 간다(결정 0630)', async () => {
    useFakeTimers();
    const { router } = open(
      { join: [waiting(1)], check: [() => problem(404, 'NOT_FOUND')] },
      [detailResponse()],
      [WORK_PATH, { pathname: SEAT_PATH, state: FROM_WORK_STATE }],
    );
    await advance(0);
    await advance(3000);

    fireEvent.click(page().getByRole('button', { name: '나가기' }));
    await advance(0);

    expect(router.state.location.pathname).toBe(WORK_PATH);
  });

  it('R12: 작품 화면의 시간 버튼으로 들어와 "대기 취소"를 누르면 작품 화면으로 돌아간다', async () => {
    const { router, user } = open({ join: [waiting(1)], check: [waiting(1)] }, [detailResponse()], WORK_PATH);
    const times = await screen.findByRole('list', { name: '시간' });
    await user.click(within(times).getAllByRole('link')[0]);
    await page().findByText(WAITING);

    await user.click(page().getByRole('button', { name: '대기 취소' }));

    await screen.findByRole('heading', { level: 1, name: '회차 선택' });
    expect(router.state.location.pathname).toBe(WORK_PATH);
  });

  it('R6·R12: 로그인하지 않고 작품 화면에서 들어와 로그인을 거쳐도 "대기 취소"는 작품 화면으로 돌아간다(결정 0630)', async () => {
    server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 })));
    detailSequence(detailResponse());
    queueServer({ join: [waiting(1)], check: [waiting(1)] });
    const { router, user } = renderApp([WORK_PATH, { pathname: SEAT_PATH, state: FROM_WORK_STATE }]);
    await user.type(await screen.findByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));
    await page().findByText(WAITING);

    await user.click(page().getByRole('button', { name: '대기 취소' }));

    await screen.findByRole('heading', { level: 1, name: '회차 선택' });
    expect(router.state.location.pathname).toBe(WORK_PATH);
  });
});

describe('좌석 선택 화면: 입장이 끝남(R13)', () => {
  it.each([
    ['409 ADMISSION_EXPIRED', 'ADMISSION_EXPIRED' as const],
    ['409 ADMISSION_REQUIRED', 'ADMISSION_REQUIRED' as const],
  ])('R13: "좌석 선택 완료"가 %s면 그 문구와 "다시 줄 서기"를 보여 주고 "좌석 선택 완료"를 막으며, 좌석을 고쳐도 남는다', async (_, code) => {
    const { user } = open({});
    holdHandler(() => problem(409, code));
    await user.click(await page().findByRole('button', { name: 'A1 선택 가능' }));
    await user.click(seat('A2 선택 가능'));

    await user.click(submitButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE[code]);
    expect(page().getByRole('button', { name: '다시 줄 서기' })).toBeInTheDocument();
    expect(submitButton()).toBeDisabled();
    expectSummary('A1, A2', '60,000원');
    expect(seat('A3 선택 가능')).toBeEnabled();
    await user.click(seat('A3 선택 가능'));
    await user.click(seat('A1 선택됨'));
    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE[code]);
    expect(page().getByRole('button', { name: '다시 줄 서기' })).toBeInTheDocument();
    expect(submitButton()).toBeDisabled();
    expectSummary('A2, A3', '60,000원');
  });

  it('R13·R11: "다시 줄 서기"는 고른 좌석을 비우고 좌석 알림 연결을 닫고 줄 서기를 보내며, 응답 전에는 "불러오는 중입니다.", WAITING이면 대기 표시를 보여 준다', async () => {
    const rejoined = gate();
    const { user, queue } = open({ join: [admitted, async () => (await rejoined.opened, waiting(6)())], check: [waiting(6)] });
    holdHandler(() => problem(409, 'ADMISSION_EXPIRED'));
    await user.click(await page().findByRole('button', { name: 'A1 선택 가능' }));
    await user.click(submitButton());
    await page().findByRole('alert');
    const source = liveEventSource();

    await user.click(page().getByRole('button', { name: '다시 줄 서기' }));

    await waitFor(() => expect(queue.count('POST')).toBe(2));
    expect(page().getByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(seatGroup()).not.toBeInTheDocument();
    expect(page().queryByText(GUIDE)).not.toBeInTheDocument();
    await waitFor(() => expect(source.closed).toBe(true));
    rejoined.open();
    await page().findByText(WAITING);
    expect(waitingDisplay().getByText('내 앞에 6명')).toBeInTheDocument();
    expect(openEventSources()).toHaveLength(0);
  });

  it('R13: "다시 줄 서기" 뒤 줄이 없으면(ADMITTED) 빈 선택으로 바로 배치도를 보여 주고 다시 연결한다', async () => {
    const { user, queue } = open({ join: [admitted] });
    const holds = holdHandler(() => problem(409, 'ADMISSION_EXPIRED'));
    await user.click(await page().findByRole('button', { name: 'A1 선택 가능' }));
    await user.click(submitButton());
    await page().findByRole('alert');

    await user.click(page().getByRole('button', { name: '다시 줄 서기' }));

    await waitFor(() => expect(queue.count('POST')).toBe(2));
    await page().findByRole('button', { name: 'A1 선택 가능' });
    expectSummary('없음', '0원');
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '다시 줄 서기' })).not.toBeInTheDocument();
    expect(page().getByText(GUIDE)).toBeInTheDocument();
    await waitFor(() => expect(openEventSources()).toHaveLength(1));
    await user.click(seat('A2 선택 가능'));
    expect(submitButton()).toBeEnabled();
    expect(holds).toHaveLength(1);
  });

  it('R13: "좌석 선택 완료"가 503 QUEUE_UNAVAILABLE이면 문구를 보여 주고 고른 좌석을 그대로 두며, 다시 누르면 다시 보낸다', async () => {
    const { user } = open({});
    const holds = holdHandler(() => problem(503, 'QUEUE_UNAVAILABLE'));
    await user.click(await page().findByRole('button', { name: 'A1 선택 가능' }));

    await user.click(submitButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.QUEUE_UNAVAILABLE);
    expectSummary('A1', '30,000원');
    expect(page().queryByRole('button', { name: '다시 줄 서기' })).not.toBeInTheDocument();
    await waitFor(() => expect(submitButton()).toBeEnabled());
    await user.click(submitButton());
    await waitFor(() => expect(holds).toHaveLength(2));
  });
});

describe('좌석 선택 화면: 떠날 때의 반납', () => {
  it.each([
    ['입장해 있음', admitted],
    ['기다리는 중', waiting(2)],
  ])('%s일 때 헤더의 "커튼콜"로 떠나면 나가기를 토큰과 함께 보낸다', async (_, joinResponse) => {
    const { router, user, queue } = open({ join: [joinResponse], check: [joinResponse] });
    await page().findByText(joinResponse === admitted ? GUIDE : WAITING);

    await user.click(header().getByRole('link', { name: '커튼콜' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(queue.requests.filter((request) => request.method === 'DELETE')).toEqual([
      { method: 'DELETE', performanceId: '7', authorization: 'Bearer token-1' },
    ]);
  });

  it('R12: 브라우저 뒤로가기로 떠나면 나가기를 보낸다', async () => {
    const { router, queue } = open({}, [detailResponse()], ['/', SEAT_PATH]);
    await page().findByText(GUIDE);

    await act(() => router.navigate(-1));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(queue.count('DELETE')).toBe(1);
  });

  it('R12: 나가기는 응답을 기다리지 않고 이동하며, 실패해도 이동은 그대로다', async () => {
    const leaving = gate();
    const { router, user, queue } = open({ leave: [async () => (await leaving.opened, problem(503, 'QUEUE_UNAVAILABLE'))] });
    await page().findByText(GUIDE);

    await user.click(header().getByRole('link', { name: '커튼콜' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(queue.count('DELETE')).toBe(1);
    leaving.open();
    await act(async () => {});
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('R12: 선점에 성공해 결제 화면으로 가면 나가기를 보내지 않는다(입장을 결제 화면까지 가져간다)', async () => {
    const { user, queue } = open({});
    holdHandler(() => HttpResponse.json(aHold({ id: 31 }), { status: 201 }));
    server.use(holdQueryHandler(aHold({ id: 31 })));
    await user.click(await page().findByRole('button', { name: 'A1 선택 가능' }));

    await user.click(submitButton());

    await page().findByRole('heading', { level: 1, name: '결제' });
    await act(async () => {});
    expect(queue.count('DELETE')).toBe(0);
  });

  it('R12: StrictMode(개발 서버)로 그려도 들어오자마자 나가기를 보내지 않고, 떠날 때는 한 번 보낸다', async () => {
    const { user, queue } = open({}, [detailResponse()], SEAT_PATH, { strict: true });
    await page().findByText(GUIDE);
    await act(async () => {});
    expect(queue.count('DELETE')).toBe(0);

    await user.click(header().getByRole('link', { name: '커튼콜' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(queue.count('DELETE')).toBe(1);
  });

  it('R12: 로그아웃하면 토큰을 지우기 전에(토큰을 붙여) 나가기를 보내고 공연 목록으로 간다', async () => {
    const { router, user, queue } = open({ join: [waiting(1)], check: [waiting(1)] });
    await page().findByText(WAITING);

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(getAccessToken()).toBeNull();
    expect(queue.requests.filter((request) => request.method === 'DELETE')).toEqual([
      { method: 'DELETE', performanceId: '7', authorization: 'Bearer token-1' },
    ]);
  });

  it('R12: 줄 서기 응답을 받기 전에 떠나도 곧바로 이동하고 나가기를 한 번 보낸다(순서가 뒤집혀 남은 자리는 서버가 2분·5분 뒤 정리한다, 결정 0637)', async () => {
    const joined = gate();
    const { router, user, queue } = open({ join: [async () => (await joined.opened, admitted())] });
    await page().findByText('불러오는 중입니다.');
    await waitFor(() => expect(queue.count('POST')).toBe(1));

    await user.click(header().getByRole('link', { name: '커튼콜' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    await waitFor(() => expect(queue.count('DELETE')).toBe(1));
    joined.open();
    await act(() => settleRequests());
    expect(queue.count('DELETE')).toBe(1);
  });

  it('R12: 줄 서기 응답을 받기 전에 로그아웃하면 기다리지 않고, 나가기를 토큰을 지우기 전에(토큰을 붙여) 한 번 보낸다', async () => {
    const joined = gate();
    const { user, queue } = open({ join: [async () => (await joined.opened, waiting(1)())], check: [waiting(1)] });
    await page().findByText('불러오는 중입니다.');
    await waitFor(() => expect(queue.count('POST')).toBe(1));

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(getAccessToken()).toBeNull();
    await waitFor(() => expect(queue.count('DELETE')).toBe(1));
    joined.open();
    await act(() => settleRequests());
    expect(queue.requests.filter((request) => request.method === 'DELETE')).toEqual([
      { method: 'DELETE', performanceId: '7', authorization: 'Bearer token-1' },
    ]);
  });

  it('R6: 줄 서기 응답 전에 공연 목록으로 떠났는데 그 줄 서기가 401 AUTH_REQUIRED면 공연 목록에 그대로 있고 로그인만 지운다(결정 0634)', async () => {
    const joined = gate();
    const { router, user, queue } = open({ join: [async () => (await joined.opened, problem(401, 'AUTH_REQUIRED'))] });
    await page().findByText('불러오는 중입니다.');
    await waitFor(() => expect(queue.count('POST')).toBe(1));
    await user.click(header().getByRole('link', { name: '커튼콜' }));
    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    await waitFor(() => expect(queue.count('DELETE')).toBe(1));

    joined.open();

    await waitFor(() => expect(getAccessToken()).toBeNull());
    await act(async () => {});
    expect(router.state.location.pathname).toBe('/');
    expect(header().getByRole('link', { name: '로그인' })).toBeInTheDocument();
    expect(queue.count('DELETE')).toBe(1);
  });

  it('R6: 로그인이 만료된 채 "내 예매"(로그인이 필요한 화면)로 떠나면 로그인 화면으로 간다(빈 화면에 남지 않는다, 결정 0634)', async () => {
    let leaveAnswered!: () => void;
    const leaveDone = new Promise<void>((resolve) => (leaveAnswered = resolve));
    const { router, user } = open({
      leave: [
        () => {
          setTimeout(leaveAnswered, 0);
          return problem(401, 'AUTH_REQUIRED');
        },
      ],
    });
    // 내 예매 요청은 같은(만료된) 토큰으로 가고, 나가기의 401이 토큰을 지운 뒤에 401을 받는다.
    server.use(
      http.get('/api/reservations', async () => {
        await leaveDone;
        await new Promise((resolve) => setTimeout(resolve, 0));
        return problem(401, 'AUTH_REQUIRED');
      }),
    );
    await page().findByText(GUIDE);

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '로그인' });
    expect(router.state.location.pathname).toBe('/login');
    expect(getAccessToken()).toBeNull();
  });

  it('R6: 로그인이 만료된 채 공연 목록으로 떠나 나가기가 401 AUTH_REQUIRED면 공연 목록에 그대로 있고, 저장된 로그인만 지운다(결정 0632·0634)', async () => {
    const { router, user, queue } = open({ leave: [() => problem(401, 'AUTH_REQUIRED')] });
    await page().findByText(GUIDE);

    await user.click(header().getByRole('link', { name: '커튼콜' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    await waitFor(() => expect(getAccessToken()).toBeNull());
    expect(queue.count('DELETE')).toBe(1);
    await act(async () => {});
    expect(router.state.location.pathname).toBe('/');
    expect(screen.getByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    expect(header().getByRole('link', { name: '로그인' })).toBeInTheDocument();
  });

  it('R12: 공연 상세가 404라 줄을 서지 않았으면 떠날 때 나가기를 보내지 않는다', async () => {
    const { user, queue } = open({}, [() => problem(404, 'NOT_FOUND')]);
    await page().findByRole('alert');

    await user.click(page().getByRole('link', { name: '공연 목록' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(queue.count('DELETE')).toBe(0);
  });
});
