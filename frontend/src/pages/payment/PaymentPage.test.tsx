import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { REQUEST_TIMEOUT_MS } from '../../api/client';
import type { Hold, PaymentPreparation } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import {
  aHold,
  aPaymentPreparation,
  aPaymentResult,
  aPerformance,
  aPerformanceDetail,
  aReservation,
  aSeat,
  aSeatRef,
} from '../../test/data';
import {
  confirmPaymentHandler,
  HOLD_PATH,
  holdCreatedHandler,
  holdHandler,
  holdReleaseHandler,
  PAYMENT_CONFIRM_PATH,
  PAYMENTS_PATH,
  performanceDetailHandler,
  preparePaymentHandler,
  problem,
  queueHandlers,
  reservationsHandler,
  type QueueRequestRecord,
  worksHandler,
  type PaymentRequestRecord,
} from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { renderApp } from '../../test/renderApp';
import { TOSS_LOAD_TIMEOUT_MS } from './tossCheckout';
import { server, settleRequests } from '../../test/server';

// 토스 결제창 SDK(npm @tosspayments/tosspayments-sdk)는 흉내 낸다. 실제 토스 스크립트를 불러오지 않는다(결정 0573).
const toss = vi.hoisted(() => ({
  loadTossPayments: vi.fn(),
  payment: vi.fn(),
  requestPayment: vi.fn(),
}));
vi.mock('@tosspayments/tosspayments-sdk', () => ({ ANONYMOUS: '@@ANONYMOUS', loadTossPayments: toss.loadTossPayments }));

beforeEach(() => {
  // 좌석 선택 화면은 줄을 서고(spec 7.2), 결제 화면은 떠날 때 줄을 나간다(spec 7.3). 대기열은 바로 입장, 나가기는 204로 둔다.
  server.use(...queueHandlers());
  toss.loadTossPayments.mockReset().mockImplementation(() => Promise.resolve({ payment: toss.payment }));
  toss.payment.mockReset().mockImplementation(() => ({ requestPayment: toss.requestPayment }));
  // Redirect 방식의 결제창은 돌아올 주소로 페이지를 옮기므로, 열린 동안 약속이 끝나지 않는 것으로 흉내 낸다.
  toss.requestPayment.mockReset().mockImplementation(() => new Promise<void>(() => {}));
});

const PAGE_PATH = '/holds/31';
const SEAT_PATH = '/performances/7';
const ORDER_ID = 'c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f';
const PAYMENT_KEY = 'tgen_20261202140312abcde';
const SUCCESS_PATH = `${PAGE_PATH}?payment=success&paymentKey=${PAYMENT_KEY}&orderId=${ORDER_ID}&amount=60000`;
const CONFIRM_BODY = { orderId: ORDER_ID, paymentKey: PAYMENT_KEY, amount: 60000 };

const performance = aPerformance({
  id: 7,
  title: '한여름 밤의 꿈',
  venue: '혜화 소극장',
  startsAt: '2027-01-15T15:30:00Z',
  price: 30000,
});
const seatRefs = [aSeatRef({ id: 101, row: 'A', number: 1 }), aSeatRef({ id: 103, row: 'A', number: 3 })];

function hold(overrides: Partial<Hold> = {}): Hold {
  return aHold({
    id: 31,
    status: 'ACTIVE',
    performance,
    seats: seatRefs,
    amount: 60000,
    expiresAt: '2026-12-01T10:05:00Z',
    ...overrides,
  });
}

const fakePrepared = aPaymentPreparation({ orderId: ORDER_ID, orderName: '한여름 밤의 꿈 2석', amount: 60000, gateway: 'FAKE', clientKey: null });
const tossPrepared = aPaymentPreparation({
  orderId: ORDER_ID,
  orderName: '한여름 밤의 꿈 2석',
  amount: 60000,
  gateway: 'TOSS',
  clientKey: 'test_ck_abc',
});

const approved = aPaymentResult({
  paymentId: 9,
  amount: 60000,
  reservation: aReservation({ id: 5, performance, seats: seatRefs, amount: 60000, reservedAt: '2026-12-01T10:03:00Z' }),
});

const LIMIT_NOTICE = '선택한 좌석은 5분 동안 잡아 둡니다. 5분 안에 결제해 주세요.';
const TEST_PAYMENT_NOTICE = '테스트 결제라 실제로 돈이 나가지 않습니다.';
const PROCESSING = '결제를 처리하는 중입니다.';
const CANCELED = '결제를 취소했습니다.';
const MESSAGE = {
  HOLD_EXPIRED: '좌석 선점 시간(5분)이 지났습니다. 좌석을 다시 선택해 주세요.',
  HOLD_EXPIRED_AFTER_CHECKOUT: '좌석 선점 시간(5분)이 지나 결제하지 않았습니다. 좌석을 다시 선택해 주세요.',
  PERFORMANCE_STARTED: '이미 시작된 공연이라 예매할 수 없습니다.',
  PAYMENT_FAILED: '결제가 승인되지 않았습니다. 다시 시도해 주세요.',
  PAYMENT_GATEWAY_ERROR: '결제 서비스에서 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
  NOT_FOUND: '요청한 정보를 찾을 수 없습니다.',
  INVALID_INPUT: '입력한 내용을 확인해 주세요.',
  INTERNAL_ERROR: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
  NO_RESPONSE: '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
};
const FAKE_PAYMENT_KEY = /^fake_[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

/** 화면 본문(main). 공통 헤더의 메뉴와 섞이지 않게 여기서 찾는다. */
function page() {
  return within(screen.getByRole('main'));
}

function header() {
  return within(screen.getByRole('banner'));
}

function payButton() {
  return page().getByRole('button', { name: '결제하기' });
}

function retryButton() {
  return page().getByRole('button', { name: '다시 시도' });
}

function backButton() {
  return page().getByRole('button', { name: '뒤로 가기' });
}

/** 가짜 결제창. 앱 안의 창은 본문(main) 밖에 그린다(결정 0380). */
function fakeCheckout() {
  return screen.getByRole('dialog', { name: '가짜 결제창' });
}

/** 응답을 테스트가 풀 때까지 붙잡아 두는 약속. */
function gate() {
  let open!: () => void;
  const opened = new Promise<void>((resolve) => (open = resolve));
  return { open, opened };
}

type Respond = () => Response | Promise<Response>;

/** 요청을 차례로 responses로 응답한다(마지막 응답을 되풀이). */
function inTurn(responses: Respond[]): Respond {
  let count = 0;
  return () => {
    const respond = responses[Math.min(count, responses.length - 1)];
    count += 1;
    return respond();
  };
}

/** 결제 준비 요청을 차례로 응답하고 받은 요청(멱등 키 헤더, 본문)을 쌓는다. */
function prepares(...responses: Respond[]) {
  const requests: PaymentRequestRecord[] = [];
  server.use(preparePaymentHandler(inTurn(responses), requests));
  return requests;
}

/** 결제 승인 요청을 차례로 응답하고 받은 요청(멱등 키 헤더, 본문)을 쌓는다. */
function confirms(...responses: Respond[]) {
  const requests: PaymentRequestRecord[] = [];
  server.use(confirmPaymentHandler(inTurn(responses), requests));
  return requests;
}

function prepared(preparation: PaymentPreparation = fakePrepared): Respond {
  return () => HttpResponse.json(preparation, { status: 201 });
}

/** 선점 해제 요청을 204로 응답하고 해제한 선점 번호를 쌓는다. 토큰 없이 오면 401이다. */
function releases() {
  const released: string[] = [];
  server.use(holdReleaseHandler(released));
  return released;
}

/** 라우터가 지난 주소(경로 + 쿼리)를 차례로 쌓는다. 가짜 결제창이 돌려보낸 주소처럼 곧바로 바뀌는 주소를 볼 때 쓴다. */
function trackLocations(router: ReturnType<typeof renderApp>['router']) {
  const seen: string[] = [];
  router.subscribe((state) => {
    const path = `${state.location.pathname}${state.location.search}`;
    if (seen[seen.length - 1] !== path) seen.push(path);
  });
  return seen;
}

/** 토큰을 저장하고 결제 화면을 열어 선점 정보가 그려질 때까지 기다린다. */
async function openPage(
  entries: string | string[] = PAGE_PATH,
  current: Hold = hold(),
  options: Parameters<typeof renderApp>[1] = {},
) {
  saveAccessToken('token-1');
  server.use(holdHandler(current));
  const rendered = renderApp(entries, options);
  await page().findByRole('heading', { level: 2, name: current.performance.title });
  return rendered;
}

/** '결제하기'를 눌러 가짜 결제창이 뜰 때까지 기다린다. */
async function openFakeCheckout(user: ReturnType<typeof renderApp>['user']) {
  await user.click(payButton());
  return within(await screen.findByRole('dialog', { name: '가짜 결제창' }));
}

async function login(user: ReturnType<typeof renderApp>['user'], token = 'token-1') {
  server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: token, expiresIn: 3600 })));
  // 라우터는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 이전 화면이 남아 있을 수 있다.
  await user.type(await screen.findByLabelText('아이디'), 'user1');
  await user.type(screen.getByLabelText('비밀번호'), 'password1');
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

/** 좌석 선택 화면에서 A1을 골라 선점하고 결제 화면으로 넘어온다(좌석 선택 화면의 201 뒤 이동). */
async function arriveFromSeatSelect() {
  saveAccessToken('token-1');
  server.use(
    performanceDetailHandler(aPerformanceDetail({ ...performance, seats: [aSeat({ id: 101, row: 'A', number: 1 })] })),
    holdCreatedHandler(hold()),
    holdHandler(hold()),
  );
  const rendered = renderApp(SEAT_PATH);
  await rendered.user.click(await page().findByRole('button', { name: 'A1 선택 가능' }));
  await rendered.user.click(page().getByRole('button', { name: '좌석 선택 완료' }));
  await page().findByRole('heading', { level: 1, name: '결제' });
  await page().findByRole('heading', { level: 2, name: performance.title });
  return rendered;
}

describe('결제 화면: 표시', () => {
  it('화면 제목 "결제" 아래에 공연 제목, 일시(한국 시간)·장소, 좌석, 금액, 제한 시간 안내, 테스트 결제 안내와 "결제하기"·"뒤로 가기"를 보여 준다', async () => {
    await openPage();

    expect(page().getByRole('heading', { level: 1, name: '결제' })).toBeInTheDocument();
    expect(page().getByText('2027. 1. 16.(토) 00:30 · 혜화 소극장')).toBeInTheDocument();
    expect(page().getByText('좌석 A1, A3')).toBeInTheDocument();
    expect(page().getByText('금액 60,000원')).toBeInTheDocument();
    expect(page().getByText(LIMIT_NOTICE)).toBeInTheDocument();
    expect(payButton()).toBeEnabled();
    expect(backButton()).toBeEnabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    // 남은 시간(시계)은 보여 주지 않는다(결정 0130).
    expect(page().queryByText(/남은 시간/)).not.toBeInTheDocument();
  });

  it('테스트 결제 안내는 5분 안내 바로 다음 줄에 평범한 글씨(알림이 아님)로 있다', async () => {
    await openPage();

    const limit = page().getByText(LIMIT_NOTICE);
    const testPayment = page().getByText(TEST_PAYMENT_NOTICE);
    expect(limit.nextElementSibling).toBe(testPayment);
    expect(testPayment).not.toHaveAttribute('role');
  });

  it('공연 정보 옆에 선점한 공연의 posterUrl 포스터를 대체 글 없이(꾸밈 그림) 하나 보여 준다', async () => {
    await openPage(PAGE_PATH, hold({ performance: { ...performance, posterUrl: '/posters/attic-seagull.svg' } }));

    expectDecorativePoster(screen.getByRole('main'), '/posters/attic-seagull.svg');
  });

  it('posterUrl이 null이면 기본 이미지를 보여 준다', async () => {
    await openPage(PAGE_PATH, hold({ performance: { ...performance, posterUrl: null } }));

    expectDecorativePoster(screen.getByRole('main'), DEFAULT_POSTER_URL);
  });

  it('포스터를 불러오지 못하면 기본 이미지로 바꾼다', async () => {
    await openPage(PAGE_PATH, hold({ performance: { ...performance, posterUrl: '/posters/no-such-file.svg' } }));

    fireEvent.error(posterIn(screen.getByRole('main')));

    expectDecorativePoster(screen.getByRole('main'), DEFAULT_POSTER_URL);
  });

  it('응답 전에는 화면 제목과 "불러오는 중입니다."를 role="status"로 보여 주고, 받으면 지운다', async () => {
    saveAccessToken('token-1');
    const { open, opened } = gate();
    server.use(
      http.get(HOLD_PATH, async () => {
        await opened;
        return HttpResponse.json(hold());
      }),
    );
    renderApp(PAGE_PATH);

    expect(page().getByRole('heading', { level: 1, name: '결제' })).toBeInTheDocument();
    expect(page().getByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();

    open();

    await page().findByRole('heading', { level: 2, name: performance.title });
    expect(page().queryByRole('status')).not.toBeInTheDocument();
  });

  it('선점이 404 NOT_FOUND면 안내 문구와 "내 예매" 링크를 보여 주고, 링크를 누르면 해제 요청을 보낸 뒤 내 예매로 간다', async () => {
    saveAccessToken('token-1');
    server.use(http.get(HOLD_PATH, () => problem(404, 'NOT_FOUND')), reservationsHandler([]));
    const released = releases();
    const { router, user } = renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();

    await user.click(page().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(router.state.location.pathname).toBe('/reservations');
    // 결제가 승인되기 전에 떠나므로 화면을 불러오지 못했어도 해제를 보낸다(spec 7.3).
    expect(released).toEqual(['31']);
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), MESSAGE.INVALID_INPUT],
    ['code 없는 오류 응답', () => new HttpResponse('Internal Server Error', { status: 500 }), MESSAGE.INTERNAL_ERROR],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])('선점 조회가 %s면 code별 안내 문구만 보여 주고 결제 버튼과 링크는 보여 주지 않는다', async (_, respond, message) => {
    saveAccessToken('token-1');
    server.use(http.get(HOLD_PATH, respond));
    renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(message);
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();
    expect(page().queryByRole('link')).not.toBeInTheDocument();
  });

  it('R6: 선점 조회가 AUTH_REQUIRED로 끝나도 결제 화면에는 "로그인이 필요합니다."를 그리지 않는다(다시 로그인한 뒤에 끝난 이전 요청)', async () => {
    saveAccessToken('expired-token');
    server.use(
      http.get(HOLD_PATH, () => {
        // 응답이 오기 전에 다른 곳에서 다시 로그인한 상황. 이전 토큰의 AUTH_REQUIRED라 공통 처리는 화면을 옮기지 않는다(결정 0043).
        saveAccessToken('new-token');
        return problem(401, 'AUTH_REQUIRED');
      }),
    );
    const { router } = renderApp(PAGE_PATH);

    await waitFor(() => expect(page().queryByRole('status')).not.toBeInTheDocument());
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
  });
});

describe('결제 화면: 만료(R3·R4)', () => {
  it('R3: 선점이 EXPIRED면 공연·좌석·금액과 만료 안내를 보여 주고, "결제하기"는 남기되 누를 수 없으며 "뒤로 가기"는 누를 수 있다', async () => {
    await openPage(PAGE_PATH, hold({ status: 'EXPIRED' }));

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.HOLD_EXPIRED);
    expect(page().getByText('좌석 A1, A3')).toBeInTheDocument();
    expect(page().getByText('금액 60,000원')).toBeInTheDocument();
    expect(payButton()).toBeDisabled();
    expect(backButton()).toBeEnabled();
  });

  it('R3: 화면은 시간을 세지 않는다. 기기 시계로 만료 시각이 지나도 선점이 ACTIVE로 왔으면 결제 버튼을 막지 않는다', async () => {
    // 기기 시계는 서버 시계와 같다는 보장이 없어 만료는 서버만 판단한다(결정 0130).
    vi.useFakeTimers({
      toFake: ['Date', 'setTimeout', 'clearTimeout', 'setInterval', 'clearInterval'],
      shouldAdvanceTime: true,
    });
    // 기기 시계가 서버보다 빨라, 들어올 때 이미 기기 시계로는 만료 시각(10:05:00)이 지났다.
    vi.setSystemTime(new Date('2026-12-01T10:05:30Z'));
    await openPage(PAGE_PATH, hold({ expiresAt: '2026-12-01T10:05:00Z' }));

    expect(payButton()).toBeEnabled();

    // 시간이 더 흘러도 화면이 스스로 막지 않는다.
    await act(() => vi.advanceTimersByTimeAsync(60_000));

    expect(payButton()).toBeEnabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(page().queryByText(/남은 시간/)).not.toBeInTheDocument();
  });

  it('R4: 결제 준비가 409 HOLD_EXPIRED면 결제창을 열지 않고 만료 안내를 보여 주며, "결제하기"는 남기되 누를 수 없고 "뒤로 가기"는 누를 수 있다', async () => {
    const { user } = await openPage();
    prepares(() => problem(409, 'HOLD_EXPIRED'));

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.HOLD_EXPIRED);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(payButton()).toBeDisabled();
    expect(backButton()).toBeEnabled();
  });

  it('R4: 결제창에서 돌아온 승인이 409 HOLD_EXPIRED면 "…지나 결제하지 않았습니다." 문구를 보여 주고 "결제하기"를 누를 수 없다', async () => {
    confirms(() => problem(409, 'HOLD_EXPIRED'));
    await openPage(SUCCESS_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.HOLD_EXPIRED_AFTER_CHECKOUT);
    expect(page().queryByText(MESSAGE.HOLD_EXPIRED)).not.toBeInTheDocument();
    expect(payButton()).toBeDisabled();
    expect(backButton()).toBeEnabled();
  });

  it('R3: 결제창 실패 주소로 돌아왔는데 선점이 이미 EXPIRED면 취소·거절 문구 대신 만료 안내를 보여 준다', async () => {
    await openPage(`${PAGE_PATH}?payment=fail&code=PAY_PROCESS_CANCELED&message=x`, hold({ status: 'EXPIRED' }));

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.HOLD_EXPIRED);
    expect(page().queryByText(CANCELED)).not.toBeInTheDocument();
    expect(payButton()).toBeDisabled();
  });
});

describe('결제 화면: 시작한 공연(R7)', () => {
  it('R7: 결제 준비가 409 PERFORMANCE_STARTED면 안내 문구와 "공연 목록" 링크를 보여 주고, "결제하기"는 남기되 누를 수 없으며 "뒤로 가기"는 누를 수 있다', async () => {
    const { user } = await openPage();
    prepares(() => problem(409, 'PERFORMANCE_STARTED'));

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PERFORMANCE_STARTED);
    expect(page().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expect(payButton()).toBeDisabled();
    expect(backButton()).toBeEnabled();
  });

  it('R7: 결제창에서 돌아온 승인이 409 PERFORMANCE_STARTED여도 같게 안내하고 "결제하기"를 누를 수 없다', async () => {
    confirms(() => problem(409, 'PERFORMANCE_STARTED'));
    await openPage(SUCCESS_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PERFORMANCE_STARTED);
    expect(page().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expect(payButton()).toBeDisabled();
    expect(backButton()).toBeEnabled();
  });

  it('R7: 409 PERFORMANCE_STARTED 뒤 "공연 목록" 링크를 누르면 해제 요청을 보낸 뒤 공연 목록으로 간다', async () => {
    const { router, user } = await openPage();
    prepares(() => problem(409, 'PERFORMANCE_STARTED'));
    server.use(worksHandler([]));
    const released = releases();
    await user.click(payButton());

    await user.click(await page().findByRole('link', { name: '공연 목록' }));

    expect(await screen.findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
    expect(released).toEqual(['31']);
  });

  it('R7: 409 PERFORMANCE_STARTED가 아닌 결제 오류에는 "공연 목록" 링크를 보여 주지 않는다', async () => {
    const { user } = await openPage();
    prepares(() => problem(409, 'HOLD_EXPIRED'));

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.HOLD_EXPIRED);
    expect(page().queryByRole('link', { name: '공연 목록' })).not.toBeInTheDocument();
  });
});

describe('결제 화면: 결제 준비', () => {
  it('R5: "결제하기"는 POST /api/payments에 holdId만 보내고 Idempotency-Key 헤더를 보내지 않는다', async () => {
    const { user } = await openPage();
    const requests = prepares(prepared());

    await openFakeCheckout(user);

    expect(requests).toEqual([{ idempotencyKey: null, body: { holdId: 31 } }]);
  });

  it('결제 준비 요청 중에는 "결제하기"와 "뒤로 가기"를 누를 수 없고 "결제를 처리하는 중입니다."를 보여 주며, 두 번 눌러도 요청은 한 번만 간다', async () => {
    const { user } = await openPage();
    const { open, opened } = gate();
    const requests = prepares(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });

    await user.dblClick(payButton());

    await waitFor(() => expect(payButton()).toBeDisabled());
    expect(backButton()).toBeDisabled();
    expect(page().getByRole('status')).toHaveTextContent(PROCESSING);

    open();

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.INTERNAL_ERROR);
    expect(page().queryByRole('status')).not.toBeInTheDocument();
    expect(payButton()).toBeEnabled();
    expect(requests).toHaveLength(1);
  });

  it('404 NOT_FOUND면 안내 문구와 "내 예매" 링크를 보여 주고 "결제하기"를 지운다', async () => {
    const { user } = await openPage();
    prepares(() => problem(404, 'NOT_FOUND'));

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(page().getByRole('link', { name: '내 예매' })).toHaveAttribute('href', '/reservations');
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();
    expect(backButton()).toBeEnabled();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), MESSAGE.INVALID_INPUT],
    ['code 없는 오류 응답', () => new HttpResponse('Internal Server Error', { status: 500 }), MESSAGE.INTERNAL_ERROR],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])('%s면 code별 안내 문구를 보여 주고, 자동으로 다시 보내지 않으며 "결제하기"를 다시 누르면 새로 준비한다', async (_, respond, message) => {
    const { user } = await openPage();
    const requests = prepares(respond, prepared());

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(message);
    expect(payButton()).toBeEnabled();
    expect(requests).toHaveLength(1);

    await openFakeCheckout(user);

    expect(requests).toHaveLength(2);
  });
});

describe('결제 화면: 가짜 결제창', () => {
  it('준비 응답이 FAKE면 토스 SDK를 불러오지 않고 가짜 결제창(제목, 안내, 주문 이름, 금액, 세 버튼)을 띄우며 처리 중 문구를 지운다', async () => {
    const { user } = await openPage();
    prepares(prepared());

    const dialog = await openFakeCheckout(user);

    expect(dialog.getByText('개발·자동 검증용 결제창입니다. 토스를 부르지 않습니다.')).toBeInTheDocument();
    expect(dialog.getByText('한여름 밤의 꿈 2석')).toBeInTheDocument();
    expect(dialog.getByText('60,000원')).toBeInTheDocument();
    expect(dialog.getByRole('button', { name: '승인' })).toBeEnabled();
    expect(dialog.getByRole('button', { name: '카드 거절' })).toBeEnabled();
    expect(dialog.getByRole('button', { name: '결제 취소' })).toBeEnabled();
    expect(fakeCheckout()).toHaveAttribute('aria-modal', 'true');
    // 창을 열면 초점은 '결제 취소'(결제하지 않는 쪽)에 둔다(결정 0380의 창 규칙).
    await waitFor(() => expect(dialog.getByRole('button', { name: '결제 취소' })).toHaveFocus());
    expect(page().queryByText(PROCESSING)).not.toBeInTheDocument();
    expect(toss.loadTossPayments).not.toHaveBeenCalled();
  });

  it('"승인"은 성공 주소(paymentKey=fake_<UUID>, orderId, amount)로 돌아가 곧바로 그 세 값으로 승인을 보내고, 결제창으로 오가는 동안 선점을 해제하지 않는다', async () => {
    const released = releases();
    const { router, user } = await openPage();
    const locations = trackLocations(router);
    prepares(prepared());
    const requests = confirms(() => HttpResponse.json(approved, { status: 201 }));
    const dialog = await openFakeCheckout(user);

    await user.click(dialog.getByRole('button', { name: '승인' }));

    expect(await page().findByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    const returned = new URL(locations[0], window.location.origin);
    expect(returned.pathname).toBe(PAGE_PATH);
    expect(returned.searchParams.get('payment')).toBe('success');
    expect(returned.searchParams.get('paymentKey')).toMatch(FAKE_PAYMENT_KEY);
    expect(returned.searchParams.get('orderId')).toBe(ORDER_ID);
    expect(returned.searchParams.get('amount')).toBe('60000');
    expect(requests).toEqual([
      { idempotencyKey: null, body: { orderId: ORDER_ID, paymentKey: returned.searchParams.get('paymentKey'), amount: 60000 } },
    ]);
    expect(released).toEqual([]);
  });

  it('"카드 거절"은 실패 주소(code=REJECT_CARD_COMPANY, message, orderId)로 돌아가 승인 없이 결제 거절 문구를 보여 주고, "결제하기"로 다시 결제할 수 있다', async () => {
    const released = releases();
    const { router, user } = await openPage();
    const locations = trackLocations(router);
    const requests = prepares(prepared());
    const dialog = await openFakeCheckout(user);

    await user.click(dialog.getByRole('button', { name: '카드 거절' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_FAILED);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    const returned = new URL(locations[0], window.location.origin);
    expect(returned.pathname).toBe(PAGE_PATH);
    expect(returned.searchParams.get('payment')).toBe('fail');
    expect(returned.searchParams.get('code')).toBe('REJECT_CARD_COMPANY');
    expect(returned.searchParams.get('message')).not.toBe('');
    expect(returned.searchParams.get('orderId')).toBe(ORDER_ID);
    expect(payButton()).toBeEnabled();
    expect(released).toEqual([]);

    await openFakeCheckout(user);

    expect(requests).toHaveLength(2);
  });

  it.each([
    ['"결제 취소"', async (user: ReturnType<typeof renderApp>['user'], dialog: ReturnType<typeof within>) =>
      user.click(dialog.getByRole('button', { name: '결제 취소' }))],
    ['Esc', async (user: ReturnType<typeof renderApp>['user'], dialog: ReturnType<typeof within>) => {
      // 창은 그린 뒤의 effect가 '결제 취소'로 초점을 옮긴다. 초점이 창 안에 들어온 뒤에 Esc를 누른다(#192).
      await waitFor(() => expect(dialog.getByRole('button', { name: '결제 취소' })).toHaveFocus());
      await user.keyboard('{Escape}');
    }],
  ])('%s는 실패 주소(code=PAY_PROCESS_CANCELED, orderId 없음)로 돌아가 "결제를 취소했습니다."를 보여 주고 다시 결제할 수 있다', async (_, cancel) => {
    const { router, user } = await openPage();
    const locations = trackLocations(router);
    prepares(prepared());
    const dialog = await openFakeCheckout(user);

    await cancel(user, dialog);

    // '결제를 처리하는 중입니다.'도 status라, 처음 보이는 status가 아니라 그 문구가 바뀔 때까지 기다린다(#192).
    await waitFor(() => expect(page().getByRole('status')).toHaveTextContent(CANCELED));
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    const returned = new URL(locations[0], window.location.origin);
    expect(returned.searchParams.get('payment')).toBe('fail');
    expect(returned.searchParams.get('code')).toBe('PAY_PROCESS_CANCELED');
    expect(returned.searchParams.has('orderId')).toBe(false);
    expect(payButton()).toBeEnabled();
  });
});

describe('결제 화면: 토스 결제창', () => {
  it('준비 응답이 TOSS면 clientKey로 SDK를 불러와 카드 통합결제창을 비회원으로 열고(주문 값 그대로, 돌아올 주소), 가짜 결제창은 띄우지 않는다', async () => {
    const released = releases();
    const { user } = await openPage();
    prepares(prepared(tossPrepared));

    await user.click(payButton());

    await waitFor(() => expect(toss.requestPayment).toHaveBeenCalledTimes(1));
    expect(toss.loadTossPayments).toHaveBeenCalledWith('test_ck_abc');
    expect(toss.payment).toHaveBeenCalledWith({ customerKey: '@@ANONYMOUS' });
    expect(toss.requestPayment).toHaveBeenCalledWith({
      method: 'CARD',
      amount: { currency: 'KRW', value: 60000 },
      orderId: ORDER_ID,
      orderName: '한여름 밤의 꿈 2석',
      successUrl: `${window.location.origin}/holds/31?payment=success`,
      failUrl: `${window.location.origin}/holds/31?payment=fail`,
      card: { flowMode: 'DEFAULT' },
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    // 결제창이 열려 있는 동안은 처리 중 문구를 그대로 두고, 결제창으로 가는 것은 떠나는 것이 아니라 해제하지 않는다.
    expect(page().getByRole('status')).toHaveTextContent(PROCESSING);
    expect(released).toEqual([]);
  });

  it.each([
    ['SDK를 불러오지 못함', () => toss.loadTossPayments.mockRejectedValue(new Error('script load failed'))],
    ['결제창을 여는 호출이 오류로 끝남', () => toss.requestPayment.mockRejectedValue({ code: 'NETWORK_ERROR', message: 'x' })],
    ['결제창을 여는 호출이 오류 아닌 값을 던짐', () => toss.requestPayment.mockRejectedValue('x')],
  ])('%s: 결제 서비스 응답 없음 문구를 보여 주고 "결제하기"를 다시 누를 수 있다', async (_, fail) => {
    fail();
    const { user } = await openPage();
    prepares(prepared(tossPrepared));

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_GATEWAY_ERROR);
    expect(page().queryByRole('status')).not.toBeInTheDocument();
    expect(payButton()).toBeEnabled();
  });

  it('TOSS인데 clientKey가 없으면 SDK를 부르지 않고 결제 서비스 응답 없음 문구를 보여 준다', async () => {
    const { user } = await openPage();
    prepares(prepared({ ...tossPrepared, clientKey: null }));

    await user.click(payButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_GATEWAY_ERROR);
    expect(toss.loadTossPayments).not.toHaveBeenCalled();
    expect(payButton()).toBeEnabled();
  });

  it('SDK를 불러오는 것이 10초 안에 끝나지 않으면 결제 서비스 응답 없음 문구를 보여 주고, "결제하기"를 다시 누를 수 있으며 떠날 수 있다(늦게 불러와도 결제창을 열지 않는다)', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    let finishLoading!: () => void;
    toss.loadTossPayments.mockImplementation(
      () => new Promise((resolve) => (finishLoading = () => resolve({ payment: toss.payment }))),
    );
    server.use(reservationsHandler([]));
    const released = releases();
    const { user } = await openPage(PAGE_PATH, hold(), { advanceTimers: (ms) => vi.advanceTimersByTime(ms) });
    prepares(prepared(tossPrepared));

    await user.click(payButton());
    await waitFor(() => expect(toss.loadTossPayments).toHaveBeenCalledTimes(1));
    await act(() => vi.advanceTimersByTimeAsync(TOSS_LOAD_TIMEOUT_MS));

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_GATEWAY_ERROR);
    expect(page().queryByText(PROCESSING)).not.toBeInTheDocument();
    expect(payButton()).toBeEnabled();

    await act(async () => finishLoading());
    expect(toss.requestPayment).not.toHaveBeenCalled();

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(released).toEqual(['31']);
  });

  it.each(['USER_CANCEL', 'PAY_PROCESS_CANCELED'])(
    '결제창을 여는 호출이 구매자 취소(%s)로 끝나면 오류가 아니라 "결제를 취소했습니다."를 보여 준다',
    async (code) => {
      toss.requestPayment.mockRejectedValue({ code, message: '취소되었습니다.' });
      const { user } = await openPage();
      prepares(prepared(tossPrepared));

      await user.click(payButton());

      // '결제를 처리하는 중입니다.'도 status라, 처음 보이는 status가 아니라 그 문구가 바뀔 때까지 기다린다(#192).
      await waitFor(() => expect(page().getByRole('status')).toHaveTextContent(CANCELED));
      expect(page().queryByRole('alert')).not.toBeInTheDocument();
      expect(payButton()).toBeEnabled();
    },
  );
});

describe('결제 화면: 결제창에서 돌아옴(성공 주소)', () => {
  it('성공 주소로 들어오면 버튼을 누르지 않아도 곧바로 세 값으로 승인을 한 번 보내고, 201이면 예매 완료를 보여 주며 주소에서 결과를 지운다', async () => {
    const requests = confirms(() => HttpResponse.json(approved, { status: 201 }));
    const { router } = await openPage(SUCCESS_PATH);

    expect(await page().findByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
    expect(page().getByRole('status')).toHaveTextContent('예매가 완료되었습니다.');
    expect(page().getByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(page().getByText('2027. 1. 16.(토) 00:30 · 혜화 소극장')).toBeInTheDocument();
    expect(page().getByText('좌석 A1, A3')).toBeInTheDocument();
    expect(page().getByText('금액 60,000원')).toBeInTheDocument();
    expect(page().getByRole('link', { name: '내 예매' })).toHaveAttribute('href', '/reservations');
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '뒤로 가기' })).not.toBeInTheDocument();
    expect(page().queryByText(LIMIT_NOTICE)).not.toBeInTheDocument();
    expect(page().queryByText(TEST_PAYMENT_NOTICE)).not.toBeInTheDocument();
    expect(requests).toEqual([{ idempotencyKey: null, body: CONFIRM_BODY }]);
    await waitFor(() => expect(`${router.state.location.pathname}${router.state.location.search}`).toBe(PAGE_PATH));
    expect(router.state.historyAction).toBe('REPLACE');
  });

  it('201이면 결제 응답의 예매 공연 포스터를 대체 글 없이 보여 준다', async () => {
    confirms(() =>
      HttpResponse.json(
        aPaymentResult({
          reservation: aReservation({ performance: { ...performance, posterUrl: '/posters/attic-seagull.svg' }, seats: seatRefs }),
        }),
        { status: 201 },
      ),
    );
    await openPage(SUCCESS_PATH, hold({ performance: { ...performance, posterUrl: null } }));

    await page().findByRole('heading', { level: 1, name: '예매 완료' });
    expectDecorativePoster(screen.getByRole('main'), '/posters/attic-seagull.svg');
  });

  it('예매 공연에 posterUrl 항목이 없는 승인 응답(posterUrl이 생기기 전에 저장된 응답)이어도 기본 이미지를 보여 준다', async () => {
    // posterUrl이 생기기 전에 저장된 결제 응답은 이 항목이 없다(#83, spec 7.5 '포스터').
    const withoutPoster: Partial<typeof performance> = { ...performance };
    delete withoutPoster.posterUrl;
    confirms(() =>
      HttpResponse.json(aPaymentResult({ reservation: aReservation({ performance: withoutPoster as typeof performance }) }), {
        status: 201,
      }),
    );
    await openPage(SUCCESS_PATH);

    await page().findByRole('heading', { level: 1, name: '예매 완료' });
    expectDecorativePoster(screen.getByRole('main'), DEFAULT_POSTER_URL);
  });

  it('결제창이 이미 쿼리가 있는 돌아올 주소에 값을 "?"로 이어 붙여도(…?payment=success?paymentKey=…) 세 값을 읽어 승인을 보낸다', async () => {
    const requests = confirms(() => HttpResponse.json(approved, { status: 201 }));
    const { router } = await openPage(`${PAGE_PATH}?payment=success?paymentKey=${PAYMENT_KEY}&orderId=${ORDER_ID}&amount=60000`);

    expect(await page().findByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
    expect(requests.map((request) => request.body)).toEqual([CONFIRM_BODY]);
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it('승인 요청 중에는 "결제하기"와 "뒤로 가기"를 누를 수 없고 "결제를 처리하는 중입니다."를 보여 준다', async () => {
    const { open, opened } = gate();
    confirms(async () => {
      await opened;
      return problem(402, 'PAYMENT_FAILED');
    });
    await openPage(SUCCESS_PATH);

    expect(page().getByText(PROCESSING)).toBeInTheDocument();
    expect(payButton()).toBeDisabled();
    expect(backButton()).toBeDisabled();

    open();

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_FAILED);
    expect(page().queryByText(PROCESSING)).not.toBeInTheDocument();
  });

  it('선점을 불러오기 전에도 승인을 보내고, 선점 조회가 404(이미 결제됨)여도 승인이 201이면 예매 완료를 보여 준다', async () => {
    saveAccessToken('token-1');
    const { open, opened } = gate();
    server.use(
      http.get(HOLD_PATH, async () => {
        await opened;
        return problem(404, 'NOT_FOUND');
      }),
    );
    const requests = confirms(() => HttpResponse.json(approved, { status: 201 }));
    renderApp(SUCCESS_PATH);

    expect(await page().findByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
    expect(requests).toHaveLength(1);

    open();
    await waitFor(() => expect(page().queryByRole('alert')).not.toBeInTheDocument());
    expect(page().getByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
  });

  it('StrictMode로 그려도 승인은 한 번만 보낸다', async () => {
    const requests = confirms(() => HttpResponse.json(approved, { status: 201 }));

    await openPage(SUCCESS_PATH, hold(), { strict: true });

    await page().findByRole('heading', { level: 1, name: '예매 완료' });
    await act(() => new Promise((resolve) => setTimeout(resolve, 50)));
    expect(requests).toHaveLength(1);
  });

  it.each([
    ['paymentKey', `${PAGE_PATH}?payment=success&orderId=${ORDER_ID}&amount=60000`],
    ['orderId', `${PAGE_PATH}?payment=success&paymentKey=${PAYMENT_KEY}&amount=60000`],
    ['amount', `${PAGE_PATH}?payment=success&paymentKey=${PAYMENT_KEY}&orderId=${ORDER_ID}`],
    ['amount(숫자가 아님)', `${PAGE_PATH}?payment=success&paymentKey=${PAYMENT_KEY}&orderId=${ORDER_ID}&amount=abc`],
  ])('세 값 중 %s가 없으면 승인을 보내지 않고 들어온 것처럼만 보여 준다', async (_, path) => {
    // 승인 핸들러를 두지 않는다. 승인을 보내면 '핸들러 없는 요청'으로 테스트가 실패한다.
    const { router } = await openPage(path);

    expect(payButton()).toBeEnabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(page().queryByText(PROCESSING)).not.toBeInTheDocument();
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it('402 PAYMENT_FAILED면 안내 문구를 보여 주고 주소에서 결과를 지우며, "결제하기"로 새 주문을 준비해 다시 결제할 수 있다', async () => {
    const confirmRequests = confirms(() => problem(402, 'PAYMENT_FAILED'));
    const { router, user } = await openPage(SUCCESS_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_FAILED);
    expect(payButton()).toBeEnabled();
    await waitFor(() => expect(router.state.location.search).toBe(''));

    const prepareRequests = prepares(prepared());
    await openFakeCheckout(user);

    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(prepareRequests).toHaveLength(1);
    expect(confirmRequests).toHaveLength(1);
  });

  it('404 NOT_FOUND면 안내 문구와 "내 예매" 링크를 보여 주고 "결제하기"를 지운다', async () => {
    confirms(() => problem(404, 'NOT_FOUND'));
    await openPage(SUCCESS_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(page().getByRole('link', { name: '내 예매' })).toHaveAttribute('href', '/reservations');
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();
    expect(backButton()).toBeEnabled();
  });

  it('400 INVALID_INPUT이면 code별 문구를 보여 주고 "결제하기"로 다시 결제할 수 있다(다시 시도가 아님)', async () => {
    confirms(() => problem(400, 'INVALID_INPUT'));
    const { router } = await openPage(SUCCESS_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.INVALID_INPUT);
    expect(payButton()).toBeEnabled();
    expect(page().queryByRole('button', { name: '다시 시도' })).not.toBeInTheDocument();
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it.each([
    ['502 PAYMENT_GATEWAY_ERROR', () => problem(502, 'PAYMENT_GATEWAY_ERROR'), MESSAGE.PAYMENT_GATEWAY_ERROR],
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
    ['code 없는 502', () => new HttpResponse(null, { status: 502 }), MESSAGE.NO_RESPONSE],
  ])('R5: 승인 결과를 모르면(%s) "결제하기" 자리에 "다시 시도"를 두고, 누르면 같은 세 값으로 승인을 다시 보낸다', async (_, unknown, message) => {
    const requests = confirms(unknown, () => HttpResponse.json(approved, { status: 201 }));
    const { router, user } = await openPage(SUCCESS_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(message);
    expect(retryButton()).toBeEnabled();
    expect(page().queryByRole('button', { name: '결제하기' })).not.toBeInTheDocument();
    expect(backButton()).toBeEnabled();
    // 다시 시도가 같은 값을 쓰도록 주소의 결과를 지우지 않는다(새로고침해도 같은 값으로 다시 보낸다).
    expect(`${router.state.location.pathname}${router.state.location.search}`).toBe(SUCCESS_PATH);
    expect(requests).toHaveLength(1);

    await user.click(retryButton());

    expect(await page().findByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
    expect(requests.map((request) => request.body)).toEqual([CONFIRM_BODY, CONFIRM_BODY]);
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });

  it('R5: 승인이 10초 동안 응답하지 않으면 응답 없음 문구와 "다시 시도"를 보여 주고, "다시 시도"는 같은 값을 보내며 그 결과가 402면 "결제하기"로 돌아온다', async () => {
    // React Testing Library는 user-event 조작 뒤 setTimeout(0)을 기다리는데, vitest의 가짜 타이머는 알아보지 못한다.
    // shouldAdvanceTime으로 가짜 시계가 실제 시간만큼은 흐르게 해 그 대기를 풀고, 10초는 advanceTimersByTimeAsync로 앞당긴다.
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    const requests = confirms(
      () => new Promise<never>(() => {}),
      () => problem(402, 'PAYMENT_FAILED'),
    );
    const { user } = await openPage(SUCCESS_PATH, hold(), { advanceTimers: (ms) => vi.advanceTimersByTime(ms) });

    await act(() => vi.advanceTimersByTimeAsync(REQUEST_TIMEOUT_MS));

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.NO_RESPONSE);
    expect(retryButton()).toBeEnabled();

    await user.click(retryButton());

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_FAILED);
    expect(payButton()).toBeEnabled();
    expect(page().queryByRole('button', { name: '다시 시도' })).not.toBeInTheDocument();
    expect(requests.map((request) => request.body)).toEqual([CONFIRM_BODY, CONFIRM_BODY]);
  });

  it('R5: "다시 시도" 요청 중에는 "다시 시도"와 "뒤로 가기"를 누를 수 없고, 두 번 눌러도 한 번만 보낸다', async () => {
    const { open, opened } = gate();
    const requests = confirms(
      () => problem(502, 'PAYMENT_GATEWAY_ERROR'),
      async () => {
        await opened;
        return HttpResponse.json(approved, { status: 201 });
      },
    );
    const { user } = await openPage(SUCCESS_PATH);
    await page().findByRole('alert');

    await user.dblClick(retryButton());

    await waitFor(() => expect(retryButton()).toBeDisabled());
    expect(backButton()).toBeDisabled();
    expect(page().getByText(PROCESSING)).toBeInTheDocument();

    open();

    await page().findByRole('heading', { level: 1, name: '예매 완료' });
    expect(requests).toHaveLength(2);
  });
});

describe('결제 화면: 결제창에서 돌아옴(실패 주소)', () => {
  it('code가 PAY_PROCESS_CANCELED면 승인 없이 "결제를 취소했습니다."(role="status")를 보여 주고, 주소에서 결과를 지우며 다시 결제할 수 있다', async () => {
    const { router } = await openPage(`${PAGE_PATH}?payment=fail&code=PAY_PROCESS_CANCELED&message=%EC%B7%A8%EC%86%8C`);

    expect(page().getByRole('status')).toHaveTextContent(CANCELED);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(payButton()).toBeEnabled();
    await waitFor(() => expect(router.state.location.search).toBe(''));
    expect(router.state.historyAction).toBe('REPLACE');
  });

  it('결제창이 실패 주소에 값을 "?"로 이어 붙여도(…?payment=fail?code=PAY_PROCESS_CANCELED…) 결제 취소로 읽는다', async () => {
    await openPage(`${PAGE_PATH}?payment=fail?code=PAY_PROCESS_CANCELED&message=x`);

    expect(page().getByRole('status')).toHaveTextContent(CANCELED);
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });

  it.each([
    ['REJECT_CARD_COMPANY', `${PAGE_PATH}?payment=fail&code=REJECT_CARD_COMPANY&message=${encodeURIComponent('토스가 보낸 문구')}&orderId=${ORDER_ID}`],
    ['code 없음', `${PAGE_PATH}?payment=fail`],
  ])('그 밖의 code(%s)면 승인 없이 결제 거절 문구를 보여 주고 토스가 붙인 message는 보여 주지 않는다', async (_, path) => {
    const { router } = await openPage(path);

    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_FAILED);
    expect(page().queryByText('토스가 보낸 문구')).not.toBeInTheDocument();
    expect(payButton()).toBeEnabled();
    await waitFor(() => expect(router.state.location.search).toBe(''));
  });
});

describe('결제 화면: 떠날 때 선점 해제', () => {
  it('승인 전에 브라우저 뒤로가기로 떠나면 해제 요청을 보낸 뒤 좌석 선택 화면으로 돌아간다', async () => {
    server.use(performanceDetailHandler(aPerformanceDetail({ ...performance, seats: [aSeat()] })));
    const released = releases();
    const { router } = await openPage([SEAT_PATH, PAGE_PATH]);

    await act(() => router.navigate(-1));

    await page().findByRole('heading', { level: 1, name: '좌석 선택' });
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(released).toEqual(['31']);
  });

  it('좌석 선택 화면의 201 뒤 이동은 실제 결제 화면을 그리고, "뒤로 가기"를 누르면 해제 요청을 보낸 뒤 기록을 되돌려 좌석 선택 화면으로 간다', async () => {
    const { router, user } = await arriveFromSeatSelect();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
    const released = releases();

    await user.click(backButton());

    await page().findByRole('button', { name: 'A1 선택 가능' });
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(router.state.historyAction).toBe('POP');
    expect(released).toEqual(['31']);
  });

  it('좌석 선택 화면에서 와서 가짜 결제창을 취소하고 돌아온 뒤에도 "뒤로 가기"는 기록을 되돌린다(같은 화면 안의 주소 바꾸기는 기록 state를 지우지 않는다)', async () => {
    const { router, user } = await arriveFromSeatSelect();
    prepares(prepared());
    const dialog = await openFakeCheckout(user);
    await user.click(dialog.getByRole('button', { name: '결제 취소' }));
    await page().findByText(CANCELED);
    await waitFor(() => expect(router.state.location.search).toBe(''));
    const released = releases();

    await user.click(backButton());

    await page().findByRole('button', { name: 'A1 선택 가능' });
    expect(router.state.historyAction).toBe('POP');
    expect(released).toEqual(['31']);
  });

  it('주소로 바로 들어왔으면 "뒤로 가기"는 해제 요청을 보낸 뒤 지금 기록을 그 공연의 좌석 선택 화면으로 바꾼다', async () => {
    server.use(performanceDetailHandler(aPerformanceDetail({ ...performance, seats: [aSeat()] })));
    const released = releases();
    const { router, user } = await openPage();

    await user.click(backButton());

    await page().findByRole('heading', { level: 1, name: '좌석 선택' });
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(router.state.historyAction).toBe('REPLACE');
    expect(released).toEqual(['31']);
  });

  it('승인 결과를 모를 때 "뒤로 가기"를 누르면 해제 요청을 보낸 뒤 좌석 선택 화면으로 간다', async () => {
    server.use(performanceDetailHandler(aPerformanceDetail({ ...performance, seats: [aSeat()] })));
    confirms(() => problem(502, 'PAYMENT_GATEWAY_ERROR'));
    const released = releases();
    const { router, user } = await openPage(SUCCESS_PATH);
    await page().findByRole('alert');

    await user.click(backButton());

    await page().findByRole('heading', { level: 1, name: '좌석 선택' });
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(released).toEqual(['31']);
  });

  it.each([
    ['내 예매', '/reservations', '내 예매'],
    ['커튼콜', '/', '공연 목록'],
  ])('헤더의 "%s"로 떠나면 해제 요청을 보낸 뒤 이동한다', async (link, path, title) => {
    server.use(reservationsHandler([]), worksHandler([]));
    const released = releases();
    const { router, user } = await openPage();

    await user.click(header().getByRole('link', { name: link }));

    await screen.findByRole('heading', { level: 1, name: title });
    expect(router.state.location.pathname).toBe(path);
    expect(released).toEqual(['31']);
  });

  it('로그아웃하면 토큰을 지우기 전에(토큰을 붙여) 해제 요청을 보내고, 토큰을 지운 뒤 공연 목록으로 간다', async () => {
    server.use(worksHandler([]));
    // 토큰 없이 오면 401을 주고 쌓지 않으므로, 쌓였으면 토큰을 붙여 보낸 것이다.
    const released = releases();
    const { router, user } = await openPage();

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(released).toEqual(['31']);
    expect(getAccessToken()).toBeNull();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('결제가 거절(402)된 뒤에 떠나도 해제 요청을 보낸다', async () => {
    server.use(reservationsHandler([]));
    const released = releases();
    confirms(() => problem(402, 'PAYMENT_FAILED'));
    const { router, user } = await openPage(SUCCESS_PATH);
    await page().findByRole('alert');

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(router.state.location.pathname).toBe('/reservations');
    expect(released).toEqual(['31']);
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR')],
    ['응답 없음', () => HttpResponse.error()],
  ])('해제 요청이 %s로 실패해도 이동한다', async (_, respond) => {
    server.use(reservationsHandler([]), http.delete(HOLD_PATH, respond));
    const { router, user } = await openPage();

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(router.state.location.pathname).toBe('/reservations');
  });

  it('해제 응답을 받은 뒤에 이동하고, 그동안 "결제하기"를 누를 수 없다', async () => {
    server.use(reservationsHandler([]));
    const { open, opened } = gate();
    const released: string[] = [];
    server.use(
      http.delete(HOLD_PATH, async ({ params }) => {
        await opened;
        released.push(String(params.holdId));
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { router, user } = await openPage();

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await waitFor(() => expect(payButton()).toBeDisabled());
    expect(router.state.location.pathname).toBe(PAGE_PATH);

    open();

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(router.state.location.pathname).toBe('/reservations');
    expect(released).toEqual(['31']);
  });

  it('결제가 승인된 뒤에는 떠나도 해제 요청을 보내지 않는다', async () => {
    server.use(reservationsHandler([]));
    const released = releases();
    confirms(() => HttpResponse.json(approved, { status: 201 }));
    const { router, user } = await openPage(SUCCESS_PATH);
    await page().findByRole('heading', { level: 1, name: '예매 완료' });

    await user.click(page().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(router.state.location.pathname).toBe('/reservations');
    expect(released).toEqual([]);
  });

  it.each([
    ['결제 준비', 'prepare'],
    ['결제 승인', 'confirm'],
  ])('%s 요청 중(응답 전)에는 뒤로가기·헤더 메뉴·로그아웃으로 떠날 수 없고 해제 요청도 보내지 않으며, 응답을 받은 뒤에는 떠날 수 있다', async (_, step) => {
    server.use(reservationsHandler([]), performanceDetailHandler(aPerformanceDetail({ ...performance, seats: [aSeat()] })));
    const released = releases();
    const { open, opened } = gate();
    const slow = async () => {
      await opened;
      return problem(402, 'PAYMENT_FAILED');
    };
    if (step === 'prepare') prepares(slow);
    else confirms(slow);
    const current = step === 'prepare' ? PAGE_PATH : SUCCESS_PATH;
    const { router, user } = await openPage([SEAT_PATH, current]);
    if (step === 'prepare') await user.click(payButton());
    await page().findByText(PROCESSING);

    await user.click(header().getByRole('link', { name: '내 예매' }));
    await user.click(header().getByRole('link', { name: '커튼콜' }));
    await user.click(header().getByRole('button', { name: '로그아웃' }));
    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe(PAGE_PATH);
    expect(page().getByRole('heading', { level: 1, name: '결제' })).toBeInTheDocument();
    expect(getAccessToken()).toBe('token-1');
    expect(released).toEqual([]);

    open();
    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_FAILED);

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(released).toEqual(['31']);
  });

  it('StrictMode로 그려도 들어오자마자 해제 요청을 보내지 않는다', async () => {
    const released = releases();

    await openPage(PAGE_PATH, hold(), { strict: true });
    await act(() => new Promise((resolve) => setTimeout(resolve, 50)));

    expect(released).toEqual([]);
    expect(payButton()).toBeEnabled();
  });
});

describe('결제 화면: 떠날 때 입장 반납(R12)', () => {
  /** 선점 해제와 대기열 나가기를 받은 순서대로 쌓는다. 토큰 없이 오면 401이고 쌓지 않는다. */
  function leaves() {
    const log: string[] = [];
    server.use(
      http.delete(HOLD_PATH, ({ request, params }) => {
        if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
        log.push(`release ${String(params.holdId)}`);
        return new HttpResponse(null, { status: 204 });
      }),
      http.delete('/api/performances/:performanceId/queue', ({ request, params }) => {
        if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
        log.push(`leave ${String(params.performanceId)}`);
        return new HttpResponse(null, { status: 204 });
      }),
    );
    return log;
  }

  it.each([
    ['내 예매', '/reservations', '내 예매'],
    ['커튼콜', '/', '공연 목록'],
  ])('R12: 헤더의 "%s"로 떠나면 선점 해제 뒤 그 공연(선점의 공연)의 대기열 나가기를 보낸다', async (link, path, title) => {
    server.use(reservationsHandler([]), worksHandler([]));
    const log = leaves();
    const { router, user } = await openPage();

    await user.click(header().getByRole('link', { name: link }));

    await screen.findByRole('heading', { level: 1, name: title });
    expect(router.state.location.pathname).toBe(path);
    await waitFor(() => expect(log).toEqual(['release 31', 'leave 7']));
  });

  it('R12·R7: 409 PERFORMANCE_STARTED 뒤 "공연 목록" 링크로 떠나도 해제 뒤 나가기를 보낸다', async () => {
    server.use(worksHandler([]));
    prepares(() => problem(409, 'PERFORMANCE_STARTED'));
    const log = leaves();
    const { user } = await openPage();
    await user.click(payButton());

    await user.click(await page().findByRole('link', { name: '공연 목록' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    await waitFor(() => expect(log).toEqual(['release 31', 'leave 7']));
  });

  it('R12: 로그아웃하면 선점 해제와 대기열 나가기를 토큰을 지우기 전에(토큰을 붙여) 보내고 공연 목록으로 간다', async () => {
    server.use(worksHandler([]));
    const log = leaves();
    const { router, user } = await openPage();

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    expect(router.state.location.pathname).toBe('/');
    expect(getAccessToken()).toBeNull();
    await waitFor(() => expect(log).toEqual(['release 31', 'leave 7']));
  });

  it('R12: "뒤로 가기"로 좌석 선택 화면에 돌아가면 선점만 해제하고 나가기는 보내지 않으며, 줄 서기가 ADMITTED라 다시 기다리지 않고 배치도를 본다', async () => {
    const log = leaves();
    const queue: QueueRequestRecord[] = [];
    server.use(...queueHandlers({}, queue));
    const { router, user } = await arriveFromSeatSelect();

    await user.click(backButton());

    await page().findByRole('button', { name: 'A1 선택 가능' });
    expect(router.state.location.pathname).toBe(SEAT_PATH);
    expect(page().getByText('입장 후 5분 안에 좌석을 선택해 주세요.')).toBeInTheDocument();
    expect(page().queryByText('입장을 기다리고 있습니다')).not.toBeInTheDocument();
    expect(log).toEqual(['release 31']);
    expect(queue.map((request) => request.method)).toEqual(['POST', 'POST']);
  });

  it('R12: 브라우저 뒤로가기로 좌석 선택 화면에 돌아가도 나가기를 보내지 않는다', async () => {
    server.use(performanceDetailHandler(aPerformanceDetail({ ...performance, seats: [aSeat()] })));
    const log = leaves();
    const { router } = await openPage([SEAT_PATH, PAGE_PATH]);

    await act(() => router.navigate(-1));

    await page().findByRole('button', { name: 'A1 선택 가능' });
    await act(() => settleRequests());
    expect(log).toEqual(['release 31']);
  });

  it('R12: 결제가 승인된 뒤 "내 예매"로 가면 나가기를 보내지 않는다(서버가 이미 반납했다)', async () => {
    server.use(reservationsHandler([]));
    const log = leaves();
    confirms(() => HttpResponse.json(approved, { status: 201 }));
    const { user } = await openPage(SUCCESS_PATH);
    await page().findByRole('heading', { level: 1, name: '예매 완료' });

    await user.click(page().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    await act(() => settleRequests());
    expect(log).toEqual([]);
  });

  it('R12: 선점을 불러오지 못해(404) 공연을 모르면 해제만 보내고 나가기는 보내지 않는다', async () => {
    server.use(reservationsHandler([]), holdHandler(hold({ id: 99 })));
    const log = leaves();
    saveAccessToken('token-1');
    const { user } = renderApp(PAGE_PATH);
    await page().findByRole('alert');

    await user.click(page().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    await act(() => settleRequests());
    expect(log).toEqual(['release 31']);
  });
});

describe('결제 화면: 로그인(R6)', () => {
  it('R6: 로그인하지 않고 결제 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 결제 화면으로 돌아온다(실제 경로)', async () => {
    server.use(holdHandler(hold()));
    const { router, user } = renderApp(PAGE_PATH);

    expect(router.state.location.pathname).toBe('/login');
    expect(screen.queryByRole('heading', { name: '결제' })).not.toBeInTheDocument();

    await login(user);

    expect(await page().findByRole('heading', { level: 2, name: performance.title })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
  });

  it('R6: 선점 조회·결제 준비·결제 승인·해제 요청에 저장된 토큰을 Bearer로 붙인다', async () => {
    saveAccessToken('token-1');
    const authorizations: Record<string, string | null> = {};
    server.use(
      reservationsHandler([]),
      http.get(HOLD_PATH, ({ request }) => {
        authorizations.get = request.headers.get('Authorization');
        return HttpResponse.json(hold());
      }),
      http.post(PAYMENTS_PATH, ({ request }) => {
        authorizations.prepare = request.headers.get('Authorization');
        return HttpResponse.json(fakePrepared, { status: 201 });
      }),
      http.post(PAYMENT_CONFIRM_PATH, ({ request }) => {
        authorizations.confirm = request.headers.get('Authorization');
        return problem(402, 'PAYMENT_FAILED');
      }),
      http.delete(HOLD_PATH, ({ request }) => {
        authorizations.release = request.headers.get('Authorization');
        return new HttpResponse(null, { status: 204 });
      }),
    );
    const { user } = renderApp(PAGE_PATH);
    await user.click(await page().findByRole('button', { name: '결제하기' }));
    await user.click(within(await screen.findByRole('dialog', { name: '가짜 결제창' })).getByRole('button', { name: '승인' }));
    await page().findByRole('alert');

    await user.click(header().getByRole('link', { name: '내 예매' }));

    await screen.findByRole('heading', { level: 1, name: '내 예매' });
    expect(authorizations).toEqual({
      get: 'Bearer token-1',
      prepare: 'Bearer token-1',
      confirm: 'Bearer token-1',
      release: 'Bearer token-1',
    });
  });

  it('R6: 결제 준비가 401 AUTH_REQUIRED면 해제 요청 없이 로그인 화면으로 가고, 다시 로그인하면 결제 화면으로 돌아와 같은 선점으로 결제할 수 있다', async () => {
    // 해제 핸들러를 두지 않는다. 해제를 보내면 '핸들러 없는 요청'으로 테스트가 실패한다.
    const requests = prepares(() => problem(401, 'AUTH_REQUIRED'), prepared());
    const { router, user } = await openPage();

    await user.click(payButton());

    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByRole('alert')).toHaveTextContent('로그인이 필요합니다.');
    expect(getAccessToken()).toBeNull();

    await login(user, 'new-token');

    await user.click(await page().findByRole('button', { name: '결제하기' }));

    expect(await screen.findByRole('dialog', { name: '가짜 결제창' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
    expect(requests.map((request) => request.body)).toEqual([{ holdId: 31 }, { holdId: 31 }]);
  });

  it('R6: 돌아온 승인이 401 AUTH_REQUIRED면 로그인 화면으로 가고, 다시 로그인하면 돌아온 값이 붙은 주소로 돌아와 같은 세 값으로 승인을 다시 보낸다', async () => {
    const requests = confirms(
      () => problem(401, 'AUTH_REQUIRED'),
      () => HttpResponse.json(approved, { status: 201 }),
    );
    saveAccessToken('token-1');
    server.use(holdHandler(hold()));
    const { router, user } = renderApp(SUCCESS_PATH);

    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');

    await login(user, 'new-token');

    expect(await page().findByRole('heading', { level: 1, name: '예매 완료' })).toBeInTheDocument();
    expect(requests.map((request) => request.body)).toEqual([CONFIRM_BODY, CONFIRM_BODY]);
    await waitFor(() => expect(`${router.state.location.pathname}${router.state.location.search}`).toBe(PAGE_PATH));
  });
});
