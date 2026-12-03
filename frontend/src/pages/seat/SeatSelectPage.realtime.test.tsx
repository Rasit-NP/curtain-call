import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { SeatStatus } from '../../api/types';
import { saveAccessToken } from '../../auth/tokenStorage';
import { aHold } from '../../test/data';
import { eventSources, liveEventSource, openEventSources } from '../../test/eventSource';
import { holdHandler as holdQueryHandler, problem, worksHandler } from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import {
  detail,
  detailResponse,
  detailSequence,
  expectSummary,
  gate,
  holdHandler,
  layout,
  page,
  queueServer,
  SEAT_PAGE_PATH,
  seat,
  seatId,
  submitButton,
} from '../../test/seatPage';
import { server, settleRequests } from '../../test/server';

// 좌석 선택 화면의 실시간 반영(R11, spec 7.2 '실시간 반영', 결정 0440·0442).
// 좌석 알림(6.16)은 흉내 EventSource(src/test/eventSource.ts)로 서버 쪽 일을 일으킨다. 연결은 테스트가 열기 전에는 열리지 않는다.
// 응답이나 화면 이동으로 화면이 바뀌어 연결을 닫는지 볼 때는, 바뀐 화면을 기다린 뒤에도 닫힐 때까지 waitFor로 기다린다(#132, 결정 0520).
// 연결은 effect 정리에서 닫는데, act 밖에서 바뀐 화면은 React가 DOM을 그린 다음 작업에서 effect 정리를 실행한다.

// 화면은 공연 상세를 받은 뒤 줄을 서고, 입장(ADMITTED)해야 배치도를 그린다(R13, spec 7.2). 대기열을 다루지 않는 테스트는 바로 입장한다.
beforeEach(() => {
  queueServer();
});

const SEAT_EVENTS_URL = '/api/performances/7/seat-events';
const DISCONNECTED = '실시간 좌석 반영이 끊겼습니다. 다시 연결하는 중입니다.';
const STARTED = '이미 시작된 공연이라 예매할 수 없습니다.';
const HOLD_LIMIT = '한 공연에서 최대 4석까지 예매할 수 있습니다.';
const SEAT_ALREADY_HELD = '이미 다른 고객이 선택한 좌석입니다. 다른 좌석을 선택해 주세요.';
const INTERNAL_ERROR = '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.';
const ALL_SEATS = ['A1', 'A2', 'A3', 'A4', 'A5', 'B1', 'B2', 'B3', 'B4', 'B5'];

function taken(seats: string) {
  return `${seats} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다.`;
}

/**
 * 좌석 선택 화면을 연다. 공연 상세 요청(화면을 열 때, 맞추기, 409 뒤 다시 불러오기)은 responses로 차례로 응답한다(마지막을 되풀이).
 * 좌석이 그려지고 알림 연결이 만들어질 때까지 기다린다. 연결은 아직 열리지 않았다.
 */
async function openSeatPage(...responses: Array<() => Response | Promise<Response>>) {
  saveAccessToken('token-1');
  const calls = detailSequence(...(responses.length > 0 ? responses : [detailResponse()]));
  const rendered = renderApp(SEAT_PAGE_PATH);
  await page().findByRole('button', { name: /^A1 / });
  // 입장하면 배치도와 함께 연결을 켠다. 연결은 그린 뒤의 effect에서 만들므로 배치도가 보인 순간에는 아직 없을 수 있다(대기열, #156).
  await waitFor(() => expect(eventSources().length).toBeGreaterThan(0));
  return { ...rendered, calls };
}

/** 지금 연결을 열고(서버가 200 text/event-stream으로 응답), 맞추려고 부른 공연 상세가 count번째 요청으로 끝날 때까지 기다린다. */
async function connect(calls: { count: number }, count: number) {
  act(() => liveEventSource().open());
  await waitFor(() => expect(calls.count).toBe(count));
  await act(() => settleRequests());
}

/** 서버가 seats 이벤트를 보낸다. changes는 좌석 표시 이름 → 새 API 상태(좌석 순서로 적는다). */
function emitSeats(changes: Record<string, SeatStatus>) {
  const seats = Object.entries(changes).map(([name, status]) => ({ id: seatId(name), status }));
  act(() => liveEventSource().emit('seats', { seats }));
}

function emitStarted() {
  act(() => liveEventSource().emit('started', {}));
}

function alertLines() {
  return within(page().getByRole('alert'))
    .getAllByText(/./)
    .map((line) => line.textContent);
}

function disconnectedNotice() {
  return page()
    .queryAllByRole('status')
    .find((element) => element.textContent === DISCONNECTED);
}

function useFakeTimers() {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] });
}

/** 가짜 타이머를 ms만큼 앞당긴다. 그 사이의 요청 응답과 화면 갱신도 처리한다. */
async function advance(ms: number) {
  await act(() => vi.advanceTimersByTimeAsync(ms));
}

function expectAllSeatsUnavailable() {
  const seats = within(page().getByRole('group', { name: '좌석' })).getAllByRole('button');
  expect(seats.map((button) => button.getAttribute('aria-label'))).toEqual(ALL_SEATS.map((name) => `${name} 선택 불가`));
  for (const button of seats) expect(button).toBeDisabled();
}

describe('좌석 선택 화면: 좌석 알림 연결(R11)', () => {
  it('R11: 화면을 열면 공연 상세를 불러와 그리고, 좌석 알림(GET /api/performances/{id}/seat-events)에 연결 하나를 연다', async () => {
    await openSeatPage();

    expect(openEventSources()).toHaveLength(1);
    expect(liveEventSource().url).toBe(SEAT_EVENTS_URL);
  });

  it('R6: 좌석 알림 연결은 저장된 토큰이 있어도 토큰 없이 같은 출처의 주소로 연다(주소에도 토큰을 넣지 않는다)', async () => {
    await openSeatPage();

    const source = liveEventSource();
    expect(new URL(source.url, window.location.href).origin).toBe(window.location.origin);
    expect(source.url).not.toContain('token-1');
    expect(source.withCredentials).toBe(false);
  });

  it('R11: 화면을 떠나면 연결을 닫는다', async () => {
    const { user, router } = await openSeatPage();
    server.use(worksHandler([]));
    const source = liveEventSource();

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '커튼콜' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(source.closed).toBe(true);
    expect(openEventSources()).toHaveLength(0);
  });

  it('R11: 선점 요청이 201이면 결제 화면으로 가면서 연결을 닫는다', async () => {
    server.use(holdQueryHandler(aHold({ id: 31 })));
    const { user, router, calls } = await openSeatPage();
    await connect(calls, 2);
    const source = liveEventSource();
    holdHandler(() => HttpResponse.json(aHold({ id: 31 }), { status: 201 }));
    await user.click(seat('A1 선택 가능'));

    await user.click(submitButton());

    // 라우터 위치는 결제 화면을 그리기 전에 바뀐다(결정 0065). 결제 화면이 그려진 뒤에도 연결은 effect 정리에서 따로 닫힌다.
    await screen.findByRole('heading', { level: 1, name: '결제' });
    expect(router.state.location.pathname).toBe('/holds/31');
    await waitFor(() => expect(source.closed).toBe(true));
    expect(openEventSources()).toHaveLength(0);
  });

  it('StrictMode(개발 서버)에서도 열린 연결은 하나다', async () => {
    saveAccessToken('token-1');
    detailSequence(detailResponse());

    renderApp(SEAT_PAGE_PATH, { strict: true });
    await page().findByRole('button', { name: 'A1 선택 가능' });
    // 입장하면 배치도와 함께 연결을 켜는데, 연결은 그린 뒤의 effect에서 만든다(대기열, #156). 그 effect가 돌 때까지 기다린 뒤,
    // StrictMode가 effect를 두 번 돌려도 열린 연결이 하나로 남는지 한 번 더 본다(바쁜 기기에서 effect가 늦게 돌아 간헐 실패했다, #159).
    await waitFor(() => expect(openEventSources().length).toBeGreaterThan(0));
    await act(async () => {});

    expect(openEventSources()).toHaveLength(1);
    expect(liveEventSource().url).toBe(SEAT_EVENTS_URL);
  });

  it('화면을 열 때 공연 상세가 404면 좌석 알림에 연결하지 않는다(이미 열었으면 닫는다)', async () => {
    saveAccessToken('token-1');
    detailSequence(() => problem(404, 'NOT_FOUND'));

    renderApp(SEAT_PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent('요청한 정보를 찾을 수 없습니다.');
    await waitFor(() => expect(openEventSources()).toHaveLength(0));
  });

  it('R7: 화면을 열 때 공연 상세가 409 PERFORMANCE_STARTED면 좌석 알림에 연결하지 않는다(이미 열었으면 닫는다)', async () => {
    saveAccessToken('token-1');
    detailSequence(() => problem(409, 'PERFORMANCE_STARTED'));

    renderApp(SEAT_PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(STARTED);
    await waitFor(() => expect(openEventSources()).toHaveLength(0));
  });

  it('좌석이 하나도 없는 공연은 알릴 좌석이 없어 연결을 닫는다', async () => {
    saveAccessToken('token-1');
    detailSequence(detailResponse({ seats: [] }));

    renderApp(SEAT_PAGE_PATH);

    await waitFor(() => expect(page().getByRole('status')).toHaveTextContent('좌석 정보가 없습니다.'));
    await waitFor(() => expect(openEventSources()).toHaveLength(0));
  });

  it('화면을 열 때 공연 상세가 그 밖의 오류면 지금처럼 문구만 보여 주고, 연결을 닫아 좌석을 다시 불러오지 않는다', async () => {
    saveAccessToken('token-1');
    const calls = detailSequence(() => problem(500, 'INTERNAL_ERROR'), detailResponse());

    renderApp(SEAT_PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(INTERNAL_ERROR);
    await waitFor(() => expect(openEventSources()).toHaveLength(0));
    expect(calls.count).toBe(1);
    expect(page().queryByRole('group', { name: '좌석' })).not.toBeInTheDocument();
  });
});

describe('좌석 선택 화면: 맞추기(R11)', () => {
  it('R11: 연결이 열리면 공연 상세를 다시 불러와 맞추고, 그동안 로딩 문구가 없고 좌석·"좌석 선택 완료"를 막지 않는다', async () => {
    const { open, opened } = gate();
    const { user, calls } = await openSeatPage(detailResponse(), async () => {
      await opened;
      return HttpResponse.json(layoutDetail({ A2: 'HELD' }));
    });
    await user.click(seat('A1 선택 가능'));

    act(() => liveEventSource().open());
    await waitFor(() => expect(calls.count).toBe(2));

    expect(page().queryByRole('status')).not.toBeInTheDocument();
    expect(seat('A1 선택됨')).toBeEnabled();
    expect(seat('A3 선택 가능')).toBeEnabled();
    expect(submitButton()).toBeEnabled();

    open();

    expect(await page().findByRole('button', { name: 'A2 선택 불가' })).toBeDisabled();
    expectSummary('A1', '30,000원');
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });

  it('R11: 맞추려고 불러온 공연 상세를 기다리는 동안 받은 알림은 모아 두었다가, 응답을 반영한 뒤 받은 순서대로 반영한다', async () => {
    const { open, opened } = gate();
    // 응답은 알림보다 먼저 읽은 상태다: A3·A5 선점됨.
    const { calls } = await openSeatPage(detailResponse(), async () => {
      await opened;
      return HttpResponse.json(layoutDetail({ A3: 'HELD', A5: 'HELD' }));
    });
    act(() => liveEventSource().open());
    await waitFor(() => expect(calls.count).toBe(2));

    emitSeats({ A3: 'AVAILABLE', A4: 'HELD' });

    // 응답 전에는 받은 알림을 그리지 않는다.
    expect(seat('A4 선택 가능')).toBeEnabled();
    emitSeats({ A4: 'AVAILABLE' });
    expect(seat('A4 선택 가능')).toBeEnabled();
    expect(seat('A5 선택 가능')).toBeEnabled();

    open();

    // 응답(A3·A5 선점됨) 위에 알림을 받은 순서대로: A3 풀림, A4 잡힘 → A4 풀림.
    expect(await page().findByRole('button', { name: 'A5 선택 불가' })).toBeDisabled();
    expect(seat('A3 선택 가능')).toBeEnabled();
    expect(seat('A4 선택 가능')).toBeEnabled();
  });

  // 대기열(#156) 뒤로는 입장한 뒤에야 연결하므로(spec 7.2 '연결') 화면을 열 때의 공연 상세 응답 전에는 연결이 없다.
  // 두 요청이 겹치는 경우는 409 SEAT_ALREADY_HELD 뒤 다시 불러오기와 다시 연결한 맞추기라, 그 두 요청으로 같은 순서 처리를 본다.
  it('R11: 409 뒤 다시 불러온 공연 상세를 기다리는 동안 받은 알림도 응답을 반영한 뒤 반영하고, 늦게 온 먼저 보낸 응답이 더 새로 맞춘 상태를 덮지 않는다', async () => {
    const reload = gate();
    const sync = gate();
    const { user, calls } = await openSeatPage(
      detailResponse(),
      detailResponse(),
      async () => {
        await reload.opened;
        return HttpResponse.json(layoutDetail());
      },
      async () => {
        await sync.opened;
        return HttpResponse.json(layoutDetail({ A2: 'HELD' }));
      },
    );
    await connect(calls, 2);
    holdHandler(() => problem(409, 'SEAT_ALREADY_HELD'));
    await user.click(seat('A1 선택 가능'));
    await user.click(submitButton());
    await waitFor(() => expect(calls.count).toBe(3));
    act(() => liveEventSource().fail());
    act(() => {
      window.dispatchEvent(new Event('online'));
    });
    act(() => liveEventSource().open());
    await waitFor(() => expect(calls.count).toBe(4));
    emitSeats({ A3: 'HELD' });

    // 맞추기 응답이 먼저 온다: A2 선점됨 위에 A3 알림.
    sync.open();
    expect(await page().findByRole('button', { name: 'A2 선택 불가' })).toBeDisabled();
    expect(seat('A3 선택 불가')).toBeDisabled();

    // 먼저 보낸 다시 불러오기의 응답(더 먼저 읽은 상태)이 늦게 와도 반영하지 않는다.
    reload.open();
    await act(() => settleRequests());

    expect(seat('A2 선택 불가')).toBeDisabled();
    expect(seat('A3 선택 불가')).toBeDisabled();
  });

  it('R11: 409 뒤 다시 불러온 공연 상세 응답 전에 받은 알림은 그 응답을 반영한 뒤 반영한다', async () => {
    const reload = gate();
    const { user, calls } = await openSeatPage(detailResponse(), detailResponse(), async () => {
      await reload.opened;
      return HttpResponse.json(layoutDetail());
    });
    await connect(calls, 2);
    holdHandler(() => problem(409, 'SEAT_ALREADY_HELD'));
    await user.click(seat('A1 선택 가능'));
    await user.click(submitButton());
    await waitFor(() => expect(calls.count).toBe(3));
    emitSeats({ A3: 'HELD' });

    reload.open();

    expect(await page().findByRole('button', { name: 'A3 선택 불가' })).toBeDisabled();
    expect(seat('A1 선택 가능')).toBeEnabled();
  });

  it('맞추려고 불러온 공연 상세가 404면 화면을 열 때의 404와 같이 안내 문구와 "공연 목록" 링크만 보여 주고 연결을 닫는다', async () => {
    const { user, calls } = await openSeatPage(detailResponse(), () => problem(404, 'NOT_FOUND'));
    await user.click(seat('A1 선택 가능'));
    const source = liveEventSource();

    await connect(calls, 2);

    expect(page().getByRole('alert')).toHaveTextContent('요청한 정보를 찾을 수 없습니다.');
    expect(page().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expect(page().queryByRole('group', { name: '좌석' })).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '좌석 선택 완료' })).not.toBeInTheDocument();
    expect(source.closed).toBe(true);
    expect(openEventSources()).toHaveLength(0);
  });

  it('R11: 맞추려고 불러온 공연 상세가 그 밖의 오류나 응답 없음이면 문구 없이 연결을 닫고 다시 연결하며, 다시 맞추면 반영한다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage(
      detailResponse(),
      () => problem(500, 'INTERNAL_ERROR'),
      () => HttpResponse.error(),
      detailResponse({ seats: layout({ A2: 'SOLD' }) }),
    );
    const first = liveEventSource();
    useFakeTimers();

    act(() => first.open());
    await advance(0);

    expect(calls.count).toBe(2);
    expect(first.closed).toBe(true);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    await advance(1000);
    act(() => liveEventSource().open());
    await advance(0);
    expect(calls.count).toBe(3);
    expect(openEventSources()).toHaveLength(0);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    await advance(2000);
    act(() => liveEventSource().open());
    await advance(0);

    expect(calls.count).toBe(4);
    expect(seat('A2 선택 불가')).toBeDisabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });
});

describe('좌석 선택 화면: 받은 좌석 상태(R11)', () => {
  it('R11: seats 알림을 받으면 고르지 않은 좌석의 상태와 접근성 이름이 바뀌고 문구는 없다', async () => {
    const { calls } = await openSeatPage();
    await connect(calls, 2);

    emitSeats({ A2: 'HELD', B3: 'AVAILABLE' });

    expect(seat('A2 선택 불가')).toBeDisabled();
    expect(seat('B3 선택 가능')).toBeEnabled();
    emitSeats({ A2: 'AVAILABLE', B4: 'SOLD' });
    expect(seat('A2 선택 가능')).toBeEnabled();
    expect(seat('B4 선택 불가')).toBeDisabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expectSummary('없음', '0원');
  });

  it('R11: 고른 좌석이 HELD가 되면 그 좌석만 선택에서 빼고 합계를 다시 세며, "{좌석} 좌석을 다른 고객이 먼저 선택해 선택에서 뺐습니다."를 보여 준다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    for (const name of ['A1', 'A3', 'B1']) await user.click(seat(`${name} 선택 가능`));

    emitSeats({ A3: 'HELD' });

    expect(seat('A3 선택 불가')).toBeDisabled();
    expectSummary('A1, B1', '60,000원');
    expect(page().getByRole('alert')).toHaveTextContent(taken('A3'));
    expect(seat('A1 선택됨')).toBeEnabled();
    expect(submitButton()).toBeEnabled();
  });

  it('R11: 고른 좌석이 SOLD가 되어도 같고, 한 알림에 고른 좌석 둘이 함께 잡히면 한 줄에 좌석 순서로 보여 준다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    for (const name of ['A1', 'A3', 'B1']) await user.click(seat(`${name} 선택 가능`));

    emitSeats({ A1: 'SOLD', A2: 'HELD', A3: 'HELD' });

    expectSummary('B1', '30,000원');
    expect(alertLines()).toEqual([taken('A1, A3')]);
  });

  it('R11: 잡힘 안내가 떠 있는 동안 고른 좌석이 또 잡히면 좌석을 더해 그 줄을 고친다(받은 순서가 아니라 좌석 순서, #118 세션에서 사람이 정함)', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    for (const name of ['A1', 'A3', 'A5']) await user.click(seat(`${name} 선택 가능`));

    emitSeats({ A5: 'HELD' });
    expect(alertLines()).toEqual([taken('A5')]);

    emitSeats({ A3: 'SOLD' });

    expect(alertLines()).toEqual([taken('A3, A5')]);
    expectSummary('A1', '30,000원');
  });

  it('R11: 다른 안내가 떠 있으면 지우지 않고 그 아래 줄에 잡힘 안내를 더한다(#118 세션에서 사람이 정함)', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    for (const name of ['A1', 'A2', 'A3', 'A4']) await user.click(seat(`${name} 선택 가능`));
    await user.click(seat('A5 선택 가능'));
    expect(alertLines()).toEqual([HOLD_LIMIT]);

    emitSeats({ A2: 'HELD' });

    expect(alertLines()).toEqual([HOLD_LIMIT, taken('A2')]);
    expectSummary('A1, A3, A4', '90,000원');
    emitSeats({ A4: 'HELD' });
    expect(alertLines()).toEqual([HOLD_LIMIT, taken('A2, A4')]);
  });

  it.each([
    ['다른 좌석을 고르면', 'B1 선택 가능'],
    ['고른 좌석을 취소하면', 'A1 선택됨'],
  ])('R11: 잡힘 안내는 다음 행동(%s)을 하면 모두 지운다', async (_name, button) => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    for (const name of ['A1', 'A2', 'A3', 'A4']) await user.click(seat(`${name} 선택 가능`));
    await user.click(seat('A5 선택 가능'));
    emitSeats({ A2: 'HELD' });
    expect(alertLines()).toEqual([HOLD_LIMIT, taken('A2')]);

    await user.click(seat(button));

    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });

  it('R11: 잡힘 안내는 "좌석 선택 완료"를 누르면 지운다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    for (const name of ['A1', 'A2']) await user.click(seat(`${name} 선택 가능`));
    emitSeats({ A2: 'HELD' });
    expect(page().getByRole('alert')).toHaveTextContent(taken('A2'));

    await user.click(submitButton());

    await waitFor(() => expect(page().queryByRole('alert')).not.toBeInTheDocument());
    open();
    expect(await page().findByRole('alert')).toHaveTextContent(INTERNAL_ERROR);
  });

  it('R11: 다시 연결한 뒤 맞추기에서 고른 좌석이 그사이 잡혔어도 그 좌석만 빼고 안내한다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { user, calls } = await openSeatPage(detailResponse(), detailResponse(), detailResponse({ seats: layout({ A3: 'HELD' }) }));
    await connect(calls, 2);
    for (const name of ['A1', 'A3']) await user.click(seat(`${name} 선택 가능`));
    useFakeTimers();

    act(() => liveEventSource().fail());
    await advance(1000);
    act(() => liveEventSource().open());
    await advance(0);

    expect(calls.count).toBe(3);
    expect(seat('A3 선택 불가')).toBeDisabled();
    expectSummary('A1', '30,000원');
    expect(alertLines()).toEqual([taken('A3')]);
  });

  it('좌석 목록에 없는 좌석 id의 알림은 무시한다', async () => {
    const { calls } = await openSeatPage();
    await connect(calls, 2);

    act(() => liveEventSource().emit('seats', { seats: [{ id: 999, status: 'HELD' }, { id: seatId('A2'), status: 'HELD' }] }));

    expect(seat('A2 선택 불가')).toBeDisabled();
    expect(within(page().getByRole('group', { name: '좌석' })).getAllByRole('button')).toHaveLength(10);
  });
});

describe('좌석 선택 화면: 선점 요청 중의 알림(R11)', () => {
  it('R11: "좌석 선택 완료" 요청 중에는 고른 좌석의 알림으로 선택을 빼지 않고(고르지 않은 좌석은 바뀐다), 201이면 잡힘 안내 없이 결제 화면으로 간다', async () => {
    server.use(holdQueryHandler(aHold({ id: 31 })));
    const { user, router, calls } = await openSeatPage();
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return HttpResponse.json(aHold({ id: 31 }), { status: 201 });
    });
    await user.click(seat('A1 선택 가능'));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());

    // 내 선점의 알림이 응답보다 먼저 온다.
    emitSeats({ A1: 'HELD', A2: 'HELD' });

    expect(seat('A1 선택됨')).toBeDisabled();
    expect(seat('A2 선택 불가')).toBeDisabled();
    expectSummary('A1', '30,000원');
    expect(page().queryByRole('alert')).not.toBeInTheDocument();

    open();

    await waitFor(() => expect(router.state.location.pathname).toBe('/holds/31'));
    expect(screen.queryByText(taken('A1'))).not.toBeInTheDocument();
  });

  it('R11: 요청 중에 고른 좌석이 잡히고 응답이 그 밖의 오류(500)면, 응답을 처리한 뒤 잡힌 좌석을 빼고 안내를 응답 문구 아래 줄에 더한다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    for (const name of ['A1', 'A2']) await user.click(seat(`${name} 선택 가능`));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());
    emitSeats({ A1: 'HELD' });

    open();

    await waitFor(() => expect(alertLines()).toEqual([INTERNAL_ERROR, taken('A1')]));
    expectSummary('A2', '30,000원');
    expect(seat('A1 선택 불가')).toBeDisabled();
    expect(seat('A2 선택됨')).toBeEnabled();
  });

  it('R11: 요청 중에 고른 좌석이 잡히고 응답이 409 HOLD_LIMIT_EXCEEDED면, 한도 문구 아래 줄에 잡힘 안내를 더한다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return problem(409, 'HOLD_LIMIT_EXCEEDED');
    });
    for (const name of ['A1', 'A2']) await user.click(seat(`${name} 선택 가능`));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());
    emitSeats({ A2: 'SOLD' });

    open();

    await waitFor(() => expect(alertLines()).toEqual([HOLD_LIMIT, taken('A2')]));
    expectSummary('A1', '30,000원');
  });

  it('R1: 요청 중에 고른 좌석이 잡히고 응답이 409 SEAT_ALREADY_HELD면 지금처럼 고른 좌석을 비우고 다시 불러오며 잡힘 안내는 없다', async () => {
    const { user, calls } = await openSeatPage(detailResponse(), detailResponse(), detailResponse({ seats: layout({ A1: 'HELD' }) }));
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return problem(409, 'SEAT_ALREADY_HELD');
    });
    for (const name of ['A1', 'A2']) await user.click(seat(`${name} 선택 가능`));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());
    emitSeats({ A1: 'HELD' });

    open();

    await waitFor(() => expect(calls.count).toBe(3));
    await waitFor(() => expect(seat('A2 선택 가능')).toBeEnabled());
    expect(alertLines()).toEqual([SEAT_ALREADY_HELD]);
    expect(seat('A1 선택 불가')).toBeDisabled();
    expectSummary('없음', '0원');
  });

  it('R11: 요청 중에 맞추기로 받은 상태도 고른 좌석을 빼지 않고, 응답(500) 뒤에 반영한다', async () => {
    const { user, calls } = await openSeatPage(detailResponse(), detailResponse({ seats: layout({ A1: 'HELD', A3: 'HELD' }) }));
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    for (const name of ['A1', 'A2']) await user.click(seat(`${name} 선택 가능`));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());

    await connect(calls, 2);

    expect(seat('A3 선택 불가')).toBeDisabled();
    expect(seat('A1 선택됨')).toBeDisabled();
    expectSummary('A1, A2', '60,000원');

    open();

    await waitFor(() => expect(alertLines()).toEqual([INTERNAL_ERROR, taken('A1')]));
    expectSummary('A2', '30,000원');
  });

  it('R7: 선점 요청 중에 받은 started는 응답을 처리한 뒤 반영한다: 201이면 결제 화면으로 간다', async () => {
    server.use(holdQueryHandler(aHold({ id: 31 })));
    const { user, router, calls } = await openSeatPage();
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return HttpResponse.json(aHold({ id: 31 }), { status: 201 });
    });
    await user.click(seat('A1 선택 가능'));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());

    emitStarted();

    expect(seat('A1 선택됨')).toBeDisabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    open();
    await waitFor(() => expect(router.state.location.pathname).toBe('/holds/31'));
    expect(openEventSources()).toHaveLength(0);
  });

  it('R7: 선점 요청 중에 받은 started는 응답을 처리한 뒤 반영한다: 그 밖의 오류면 응답 문구를 지우고 시작한 공연으로 막는다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    const { open, opened } = gate();
    holdHandler(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    await user.click(seat('A1 선택 가능'));
    await user.click(submitButton());
    await waitFor(() => expect(submitButton()).toBeDisabled());
    emitStarted();

    open();

    await waitFor(() => expect(alertLines()).toEqual([STARTED]));
    expect(page().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expectSummary('없음', '0원');
    expectAllSeatsUnavailable();
    expect(submitButton()).toBeDisabled();
    expect(openEventSources()).toHaveLength(0);
  });
});

describe('좌석 선택 화면: 공연 시작(R7, started)', () => {
  it('R7: started를 받으면 시작 안내와 "공연 목록" 링크를 보여 주고, 고른 좌석을 비운 뒤 모든 좌석을 막으며, 떠 있던 안내를 지우고 연결을 닫아 다시 연결하지 않는다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    for (const name of ['A1', 'A2', 'A3', 'A4']) await user.click(seat(`${name} 선택 가능`));
    await user.click(seat('A5 선택 가능'));
    emitSeats({ A4: 'HELD' });
    expect(alertLines()).toEqual([HOLD_LIMIT, taken('A4')]);
    const source = liveEventSource();

    act(() => {
      source.emit('started', {});
      // 서버가 이어서 연결을 닫는다. 화면은 started를 받자마자 닫아 그 끊김을 다시 연결할 일로 받지 않는다.
      expect(source.closed).toBe(true);
    });

    expect(alertLines()).toEqual([STARTED]);
    expect(page().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expectSummary('없음', '0원');
    expectAllSeatsUnavailable();
    expect(submitButton()).toBeDisabled();
    expect(source.closed).toBe(true);
    useFakeTimers();
    await advance(60_000);
    expect(eventSources()).toHaveLength(1);
    expect(calls.count).toBe(2);
  });

  it('R7: started를 받으면 끊김 안내도 지운다', async () => {
    useFakeTimers();
    saveAccessToken('token-1');
    const { open, opened } = gate();
    detailSequence(detailResponse(), async () => {
      await opened;
      return HttpResponse.json(layoutDetail());
    });
    renderApp(SEAT_PAGE_PATH);
    await advance(0);
    act(() => liveEventSource().open());
    await advance(5000);
    expect(disconnectedNotice()).toBeDefined();

    emitStarted();

    expect(disconnectedNotice()).toBeUndefined();
    expect(alertLines()).toEqual([STARTED]);
    open();
    await advance(0);
    expectAllSeatsUnavailable();
  });

  it('R7: 맞추려고 다시 불러온 공연 상세가 409 PERFORMANCE_STARTED면 started와 같이 보여 주고 연결을 닫아 다시 연결하지 않는다', async () => {
    const { user, calls } = await openSeatPage(detailResponse(), () => problem(409, 'PERFORMANCE_STARTED'));
    await user.click(seat('A1 선택 가능'));
    const source = liveEventSource();

    await connect(calls, 2);

    expect(alertLines()).toEqual([STARTED]);
    expect(page().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expectSummary('없음', '0원');
    expectAllSeatsUnavailable();
    expect(source.closed).toBe(true);
    useFakeTimers();
    await advance(60_000);
    expect(eventSources()).toHaveLength(1);
  });

  it('R7: 선점 요청이 409 PERFORMANCE_STARTED면 연결을 닫고 다시 연결하지 않는다', async () => {
    const { user, calls } = await openSeatPage();
    await connect(calls, 2);
    holdHandler(() => problem(409, 'PERFORMANCE_STARTED'));
    await user.click(seat('A1 선택 가능'));
    const source = liveEventSource();

    await user.click(submitButton());

    expect(await page().findByRole('alert')).toHaveTextContent(STARTED);
    await waitFor(() => expect(source.closed).toBe(true));
    useFakeTimers();
    await advance(60_000);
    expect(eventSources()).toHaveLength(1);
  });

  it('R7: 409 SEAT_ALREADY_HELD 뒤 다시 불러오기가 409 PERFORMANCE_STARTED여도 연결을 닫고 다시 연결하지 않는다', async () => {
    const { user, calls } = await openSeatPage(detailResponse(), detailResponse(), () => problem(409, 'PERFORMANCE_STARTED'));
    await connect(calls, 2);
    holdHandler(() => problem(409, 'SEAT_ALREADY_HELD'));
    await user.click(seat('A1 선택 가능'));
    const source = liveEventSource();

    await user.click(submitButton());

    await waitFor(() => expect(alertLines()).toEqual([SEAT_ALREADY_HELD, STARTED]));
    await waitFor(() => expect(source.closed).toBe(true));
  });

  it('R7: 끊긴 동안 공연이 시작해 다시 연결이 거절되면 끊김 안내가 남고 다시 연결을 계속하며, 이유를 알려고 공연 상세를 불러오지 않는다(#118 세션에서 사람이 정함)', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();

    act(() => liveEventSource().fail({ browserRetries: true }));
    for (const delay of [1000, 2000, 4000, 8000, 15_000]) {
      await advance(delay);
      // 서버가 409로 거절한다(EventSource는 열리지 않고 닫힌다).
      act(() => liveEventSource().fail());
    }

    expect(disconnectedNotice()).toBeDefined();
    expect(eventSources()).toHaveLength(6);
    expect(calls.count).toBe(2);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(seat('A1 선택 가능')).toBeEnabled();
  });
});

describe('좌석 선택 화면: 다시 연결(R11)', () => {
  it('R11: error가 오면 그 연결을 닫고(브라우저의 자동 다시 연결에 맡기지 않는다) 1초 뒤에 새로 연결한다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    const first = liveEventSource();
    useFakeTimers();

    act(() => first.fail({ browserRetries: true }));

    expect(first.closed).toBe(true);
    expect(openEventSources()).toHaveLength(0);
    await advance(999);
    expect(eventSources()).toHaveLength(1);
    await advance(1);
    expect(eventSources()).toHaveLength(2);
    expect(liveEventSource().url).toBe(SEAT_EVENTS_URL);
  });

  it('R11: 맞추지 못하는 동안 다시 연결 간격은 1·2·4·8초, 그 뒤로는 15초마다다(무작위 0초)', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();

    for (const delay of [1000, 2000, 4000, 8000, 15_000, 15_000]) {
      const count = eventSources().length;
      act(() => liveEventSource().fail());
      await advance(delay - 1);
      expect(eventSources()).toHaveLength(count);
      await advance(1);
      expect(eventSources()).toHaveLength(count + 1);
    }
    expect(calls.count).toBe(2);
  });

  it('R11: 간격마다 0~1초를 무작위로 더한다', async () => {
    const random = vi.spyOn(Math, 'random').mockReturnValue(0.5);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();

    act(() => liveEventSource().fail());
    await advance(1499);
    expect(eventSources()).toHaveLength(1);
    await advance(1);
    expect(eventSources()).toHaveLength(2);

    random.mockReturnValue(0.999);
    act(() => liveEventSource().fail());
    await advance(2998);
    expect(eventSources()).toHaveLength(2);
    await advance(1);
    expect(eventSources()).toHaveLength(3);
  });

  it('R11: 서버가 거절한 연결(열리지 않고 닫힘, 503·409 등)도 같은 간격으로 다시 연결한다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    useFakeTimers();
    saveAccessToken('token-1');
    detailSequence(detailResponse());
    renderApp(SEAT_PAGE_PATH);
    await advance(0);

    act(() => liveEventSource().fail());
    await advance(999);
    expect(eventSources()).toHaveLength(1);
    await advance(1);
    expect(eventSources()).toHaveLength(2);
    act(() => liveEventSource().fail());
    await advance(1999);
    expect(eventSources()).toHaveLength(2);
    await advance(1);
    expect(eventSources()).toHaveLength(3);
  });

  it('R11: 맞추면 다시 연결 간격을 처음(1초)으로 되돌린다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();
    act(() => liveEventSource().fail());
    await advance(1000);
    act(() => liveEventSource().fail());
    await advance(2000);
    act(() => liveEventSource().fail());
    await advance(4000);

    act(() => liveEventSource().open());
    await advance(0);
    expect(calls.count).toBe(3);
    act(() => liveEventSource().fail());

    await advance(999);
    expect(eventSources()).toHaveLength(4);
    await advance(1);
    expect(eventSources()).toHaveLength(5);
  });

  it('R11: 연결이 열리기만 하고 맞추기 전에 끊기면 간격을 되돌리지 않는다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { open, opened } = gate();
    const { calls } = await openSeatPage(detailResponse(), detailResponse(), async () => {
      await opened;
      return HttpResponse.json(layoutDetail());
    });
    await connect(calls, 2);
    useFakeTimers();
    act(() => liveEventSource().fail());
    await advance(1000);
    act(() => liveEventSource().open());
    await advance(0);
    expect(calls.count).toBe(3);

    act(() => liveEventSource().fail());

    await advance(1999);
    expect(eventSources()).toHaveLength(2);
    await advance(1);
    expect(eventSources()).toHaveLength(3);
    open();
  });

  it('R11: 지난 연결로 보낸 맞추기의 응답이 다시 연결한 뒤에 오면, 그 연결로 맞춘 것으로 보지 않는다(끊김 안내·간격 그대로)', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    useFakeTimers();
    saveAccessToken('token-1');
    const { open, opened } = gate();
    const calls = detailSequence(detailResponse(), async () => {
      await opened;
      return HttpResponse.json(layoutDetail({ A2: 'HELD' }));
    });
    renderApp(SEAT_PAGE_PATH);
    await advance(0);
    act(() => liveEventSource().open());
    await advance(0);
    expect(calls.count).toBe(2);
    act(() => liveEventSource().fail());
    await advance(1000);
    expect(eventSources()).toHaveLength(2);

    // 첫 연결로 보낸 맞추기의 응답이 이제 온다. 좌석은 반영하지만 두 번째 연결은 아직 맞추지 않았다.
    open();
    await advance(0);
    expect(seat('A2 선택 불가')).toBeDisabled();

    act(() => liveEventSource().fail());
    await advance(1999);
    expect(eventSources()).toHaveLength(2);
    await advance(1);
    expect(eventSources()).toHaveLength(3);
    await advance(2000);
    expect(disconnectedNotice()).toBeDefined();
  });

  it('R11: 기다리는 동안 브라우저가 다시 온라인이 되면(online) 바로 다시 연결한다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();
    act(() => liveEventSource().fail());
    await advance(500);

    act(() => {
      window.dispatchEvent(new Event('online'));
    });

    expect(eventSources()).toHaveLength(2);
    expect(liveEventSource().url).toBe(SEAT_EVENTS_URL);
    // 기다리던 다시 연결은 취소되어 한 번 더 연결하지 않는다.
    await advance(10_000);
    expect(eventSources()).toHaveLength(2);
  });

  it('R11: 기다리는 동안 탭이 다시 보이면 바로 다시 연결하고, 숨겨질 때는 연결하지 않는다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const visibility = vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('hidden');
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();
    act(() => liveEventSource().fail());
    await advance(500);

    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });
    expect(eventSources()).toHaveLength(1);

    visibility.mockReturnValue('visible');
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });

    expect(eventSources()).toHaveLength(2);
  });

  it('R11: 연결되어 있을 때 online이나 탭 보임이 와도 새로 연결하지 않는다', async () => {
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    const source = liveEventSource();
    vi.spyOn(document, 'visibilityState', 'get').mockReturnValue('visible');

    act(() => {
      window.dispatchEvent(new Event('online'));
      document.dispatchEvent(new Event('visibilitychange'));
    });

    expect(eventSources()).toHaveLength(1);
    expect(source.closed).toBe(false);
    expect(calls.count).toBe(2);
  });
});

describe('좌석 선택 화면: 끊김 안내', () => {
  it('끊긴 뒤 4.999초에는 끊김 안내가 없고, 5초가 지나면 배치도 위에 role="status"로 보여 주며, 다시 연결해 맞추면 지운다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();

    act(() => liveEventSource().fail());
    await advance(4999);
    expect(disconnectedNotice()).toBeUndefined();
    await advance(1);

    const notice = disconnectedNotice();
    expect(notice).toBeDefined();
    const grid = page().getByRole('group', { name: '좌석' });
    expect(notice!.compareDocumentPosition(page().getByText('무대')) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(notice!.compareDocumentPosition(grid) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();

    act(() => liveEventSource().open());
    expect(disconnectedNotice()).toBeDefined();
    await advance(0);

    expect(calls.count).toBe(3);
    expect(disconnectedNotice()).toBeUndefined();
  });

  it('화면을 연 뒤 한 번도 맞추지 못했으면 화면을 연 때부터 센다', async () => {
    useFakeTimers();
    saveAccessToken('token-1');
    detailSequence(detailResponse());
    renderApp(SEAT_PAGE_PATH);
    await advance(0);
    expect(seat('A1 선택 가능')).toBeEnabled();

    await advance(4999);
    expect(disconnectedNotice()).toBeUndefined();
    await advance(1);

    expect(disconnectedNotice()).toBeDefined();
  });

  it('맞추기에 실패해 다시 연결하는 동안에도 끊긴 때부터 계속 센다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage(detailResponse(), detailResponse(), () => problem(500, 'INTERNAL_ERROR'));
    await connect(calls, 2);
    useFakeTimers();

    act(() => liveEventSource().fail());
    await advance(1000);
    act(() => liveEventSource().open());
    await advance(0);
    expect(calls.count).toBe(3);

    await advance(3999);
    expect(disconnectedNotice()).toBeUndefined();
    await advance(1);
    expect(disconnectedNotice()).toBeDefined();
  });

  it('서버가 연결을 거절해도(503 연결 수 한도 등) 끊김 안내를 보여 준다', async () => {
    vi.spyOn(Math, 'random').mockReturnValue(0);
    const { calls } = await openSeatPage();
    await connect(calls, 2);
    useFakeTimers();

    act(() => liveEventSource().fail({ browserRetries: true }));
    await advance(1000);
    act(() => liveEventSource().fail());
    await advance(4000);

    expect(disconnectedNotice()).toBeDefined();
    expect(page().queryByText('접속이 많아 실시간 좌석 반영을 잠시 쓸 수 없습니다.')).not.toBeInTheDocument();
  });

  it('끊긴 동안에도 좌석을 고르고 "좌석 선택 완료"로 선점을 보낼 수 있다', async () => {
    useFakeTimers();
    saveAccessToken('token-1');
    detailSequence(detailResponse());
    server.use(holdQueryHandler(aHold({ id: 31 })));
    const requests = holdHandler(() => HttpResponse.json(aHold({ id: 31 }), { status: 201 }));
    const { router } = renderApp(SEAT_PAGE_PATH);
    // 줄 서기가 입장(ADMITTED)으로 끝나 배치도를 그리고 연결을 시작한 때부터 5초를 센다(대기열, #156).
    await advance(0);
    expect(seat('A1 선택 가능')).toBeInTheDocument();
    await advance(5000);
    expect(disconnectedNotice()).toBeDefined();

    fireEvent.click(seat('A1 선택 가능'));
    fireEvent.click(submitButton());
    await advance(0);

    expect(requests).toEqual([{ performanceId: 7, seatIds: [seatId('A1')] }]);
    expect(router.state.location.pathname).toBe('/holds/31');
  });
});

/** layout(statuses)로 좌석을 바꾼 공연 상세 */
function layoutDetail(statuses: Record<string, SeatStatus> = {}) {
  return detail({ seats: layout(statuses) });
}
