import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import type { ReservationDetail } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aMyReservation, aPerformance, aReservationDetail, aSeatPlace, aSeatRef, ENTRY_CODE } from '../../test/data';
import {
  cancelHandler,
  giftHandler,
  problem,
  RESERVATION_PATH,
  reservationDetailHandler,
  reservationsHandler,
  worksHandler,
  type CancelRequestRecord,
  type GiftRequestRecord,
} from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { decodeQrSvg } from '../../test/qrCode';
import { renderApp } from '../../test/renderApp';
import { server, settleRequests } from '../../test/server';

const PAGE_PATH = '/reservations/5';

const performance = aPerformance({
  id: 7,
  title: '작은 방의 햄릿',
  venue: '대학로 커튼홀',
  startsAt: '2026-12-20T10:00:00Z',
  price: 30000,
  posterUrl: '/posters/small-room-hamlet.svg',
});

// A줄 4석(2번과 3번 사이 통로)과 B줄 2석. 내 좌석은 A1, A4다(spec 6.14 예시).
const seatMap = [
  aSeatPlace({ id: 101, row: 'A', number: 1, gridRow: 1, gridColumn: 1 }),
  aSeatPlace({ id: 102, row: 'A', number: 2, gridRow: 1, gridColumn: 2 }),
  aSeatPlace({ id: 103, row: 'A', number: 3, gridRow: 1, gridColumn: 4 }),
  aSeatPlace({ id: 104, row: 'A', number: 4, gridRow: 1, gridColumn: 5 }),
  aSeatPlace({ id: 201, row: 'B', number: 1, gridRow: 2, gridColumn: 1 }),
  aSeatPlace({ id: 202, row: 'B', number: 2, gridRow: 2, gridColumn: 2 }),
];

function detail(overrides: Partial<ReservationDetail> = {}): ReservationDetail {
  return aReservationDetail({
    id: 5,
    reservationNumber: '2026-1201-4839-2071',
    performance,
    seats: [aSeatRef({ id: 101, row: 'A', number: 1 }), aSeatRef({ id: 104, row: 'A', number: 4 })],
    amount: 60000,
    reservedAt: '2026-12-01T10:03:00Z',
    cancellation: 'AVAILABLE',
    seatMap,
    ...overrides,
  });
}

/** 1석 예매(선물 창에 좌석 자리가 없다, spec 7.12) */
function oneSeat(overrides: Partial<ReservationDetail> = {}): ReservationDetail {
  return detail({ seats: [aSeatRef({ id: 101, row: 'A', number: 1 })], amount: 30000, ...overrides });
}

const GUIDE = [
  '공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.',
  '공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.',
  '취소하면 이 예매의 금액이 환불됩니다.',
  '공연 시작 전까지 다른 회원에게 닉네임으로 좌석을 골라 선물할 수 있습니다. 선물받은 예매는 다시 선물할 수 없습니다.',
];
const MESSAGE = {
  ON_SITE: '공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다.',
  CLOSED: '시작한 공연은 취소하거나 선물할 수 없습니다.',
  REGIFT: '선물받은 예매는 다시 선물할 수 없습니다.',
  GIFT_HOLD_LIMIT: '받는 분이 이 공연에서 가질 수 있는 좌석(4석)을 넘어 선물할 수 없습니다.',
  RECIPIENT_NOT_FOUND: '이 닉네임의 회원을 찾을 수 없습니다.',
  GIFT_TO_SELF: '본인에게는 선물할 수 없습니다.',
  HOLD_LIMIT_EXCEEDED: '한 공연에서 최대 4석까지 예매할 수 있습니다.',
  PERFORMANCE_STARTED: '이미 시작된 공연이라 예매할 수 없습니다.',
  NOT_FOUND: '요청한 정보를 찾을 수 없습니다.',
  REFUND_FAILED: '환불이 처리되지 않아 예매를 취소하지 못했습니다. 다시 시도해 주세요.',
  PAYMENT_GATEWAY_ERROR: '결제 서비스에서 응답을 받지 못했습니다. 잠시 후 다시 시도해 주세요.',
  INVALID_INPUT: '입력한 내용을 확인해 주세요.',
  INTERNAL_ERROR: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
  NO_RESPONSE: '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
};
const CONFIRM_TITLE = '예매를 취소할까요?';
const GIFT_TITLE = '예매 선물하기';
const NICKNAME_HINT = '한글·영문·숫자 2~10자';
const NICKNAME_REQUIRED = '받는 분 닉네임을 입력해 주세요.';
const GIFT_GUIDE = ['선물한 좌석은 내 예매에서 빠지고 되돌릴 수 없습니다.', '받는 분이 취소하면 그 좌석의 금액은 내게 환불됩니다.'];
const SEAT_REQUIRED = '선물할 좌석을 골라 주세요.';
const SPLIT_NOT_ALLOWED = '이 예매는 결제 수단 때문에 좌석을 나눠 선물할 수 없어 예매 전체를 선물합니다.';
const RESERVATION_CHANGED = '예매 내용이 바뀌었습니다. 좌석을 다시 확인해 주세요.';
/** 선물받은 예매의 보낸 사람(결제한 사람) 닉네임 */
const SENDER = '커튼콜관객';

/** 화면 본문(main). 공통 헤더의 메뉴와 섞이지 않게 여기서 찾는다. 창(dialog)은 본문 밖에 그린다. */
function page() {
  return within(screen.getByRole('main'));
}

function cancelButton() {
  return page().getByRole('button', { name: '예매 취소' });
}

function seatViewButton() {
  return page().getByRole('button', { name: '좌석 보기' });
}

function giftButton() {
  return page().getByRole('button', { name: '선물하기' });
}

/** 응답을 테스트가 풀 때까지 붙잡아 두는 약속. */
function gate() {
  let open!: () => void;
  const opened = new Promise<void>((resolve) => (open = resolve));
  return { open, opened };
}

const noContent = () => new HttpResponse(null, { status: 204 });

/** 취소 요청을 차례로 responses로 응답하고(마지막 응답을 되풀이) 받은 요청을 쌓는다. 토큰 없이 오면 401이다. */
function cancels(...responses: Array<() => Response | Promise<Response>>) {
  const requests: CancelRequestRecord[] = [];
  let count = 0;
  server.use(
    cancelHandler(() => {
      const respond = responses[Math.min(count, responses.length - 1)];
      count += 1;
      return respond();
    }, requests),
  );
  return requests;
}

/** 선물 요청을 차례로 responses로 응답하고(마지막 응답을 되풀이) 받은 요청을 쌓는다. 토큰 없이 오면 401이다. */
function gifts(...responses: Array<() => Response | Promise<Response>>) {
  const requests: GiftRequestRecord[] = [];
  let count = 0;
  server.use(
    giftHandler(() => {
      const respond = responses[Math.min(count, responses.length - 1)];
      count += 1;
      return respond();
    }, requests),
  );
  return requests;
}

/** 받은 요청 본문의 seatIds들 */
function seatIdsOf(requests: Array<{ body: string }>): unknown[] {
  return requests.map((request) => (JSON.parse(request.body) as { seatIds: unknown }).seatIds);
}

/** 받은 선물 요청의 받는 분 닉네임들 */
function recipientsOf(requests: GiftRequestRecord[]): unknown[] {
  return requests.map((request) => (JSON.parse(request.body) as { recipientNickname: unknown }).recipientNickname);
}

/** 토큰을 저장하고 예매 상세 화면을 열어 티켓 카드가 그려질 때까지 기다린다. */
async function openPage(
  entries: string | string[] = PAGE_PATH,
  current: ReservationDetail = detail(),
  options: Parameters<typeof renderApp>[1] = {},
) {
  saveAccessToken('token-1');
  server.use(reservationDetailHandler(current));
  const rendered = renderApp(entries, options);
  await page().findByRole('heading', { level: 2, name: current.performance.title });
  return rendered;
}

/** '예매 취소'를 눌러 확인 창을 연다. */
async function openConfirm(user: ReturnType<typeof renderApp>['user']) {
  await user.click(cancelButton());
  return within(await screen.findByRole('dialog', { name: CONFIRM_TITLE }));
}

/** '선물하기'를 눌러 선물 창 1단계를 연다. */
async function openGift(user: ReturnType<typeof renderApp>['user']) {
  await user.click(giftButton());
  return within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
}

/** 열려 있는 선물 창 1단계의 닉네임 칸 */
function nicknameInput() {
  return within(screen.getByRole('dialog')).getByRole('textbox', { name: '받는 분 닉네임' });
}

/** 열려 있는 선물 창 1단계의 '선물할 좌석' 묶음 */
function seatGroup() {
  return within(within(screen.getByRole('dialog')).getByRole('group', { name: '선물할 좌석' }));
}

/** 열려 있는 선물 창 1단계의 좌석 버튼 */
function seatButton(name: string) {
  return seatGroup().getByRole('button', { name });
}

/**
 * 선물 창을 열어 좌석을 고르고 nickname을 입력한 뒤 '다음'을 눌러 2단계로 간다.
 * seats는 누를 좌석 버튼 이름이고, 'all'(기본)이면 좌석 버튼을 모두 누른다(좌석 버튼이 없으면 아무것도 누르지 않는다).
 */
async function openGiftConfirm(user: ReturnType<typeof renderApp>['user'], nickname = '봄날', seats: string[] | 'all' = 'all') {
  const first = await openGift(user);
  const group = first.queryByRole('group', { name: '선물할 좌석' });
  const names = seats === 'all' ? (group === null ? [] : within(group).getAllByRole('button').map((button) => button.textContent ?? '')) : seats;
  for (const name of names) await user.click(seatButton(name));
  await user.type(first.getByRole('textbox', { name: '받는 분 닉네임' }), nickname);
  await user.click(first.getByRole('button', { name: '다음' }));
  return within(await screen.findByRole('dialog', { name: `${nickname.normalize('NFC')}님에게 선물할까요?` }));
}

/** 버튼 아래 안내(role="alert")가 lines를 이 순서로, 그것만 담고 있다. */
function expectAlertLines(lines: string[]) {
  const alert = page().getByRole('alert');
  expect((alert.textContent ?? '').replace(/\s/g, '')).toBe(lines.join('').replace(/\s/g, ''));
}

async function login(user: ReturnType<typeof renderApp>['user'], token = 'token-1') {
  server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: token, expiresIn: 3600 })));
  // 라우터는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 이전 화면이 남아 있을 수 있다.
  await user.type(await screen.findByLabelText('아이디'), 'user1');
  await user.type(screen.getByLabelText('비밀번호'), 'password1');
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

describe('예매 상세 화면: 표시', () => {
  it('화면 제목 "예매 상세" 아래 티켓 카드에 예매번호, 공연 제목, 일시(한국 시간), 장소·매수·좌석·금액을 보여 주고, 그 아래에 입장 QR 코드를 둔다', async () => {
    await openPage();

    expect(page().getByRole('heading', { level: 1, name: '예매 상세' })).toBeInTheDocument();
    const ticket = page().getByRole('article', { name: '작은 방의 햄릿' });
    expect(within(ticket).getByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    // 예매번호 → 제목 → 일시 → 장소 → 매수 → 좌석 → 금액 순서로 들어 있다.
    const text = ticket.textContent ?? '';
    let from = 0;
    for (const line of [
      '예매번호 2026-1201-4839-2071',
      '작은 방의 햄릿',
      '2026. 12. 20.(일) 19:00',
      '장소 대학로 커튼홀',
      '매수 2매',
      '좌석 A1, A4',
      '금액 60,000원',
      // spec 7.12(Issue #173): 좌석·금액 줄 아래 절취선 다음에 입장 QR 코드와 그 안내가 온다.
      '입장할 때 직원에게 이 QR 코드를 보여 주세요.',
    ]) {
      const at = text.indexOf(line, from);
      expect(at, `${line}이(가) 앞 항목 뒤에 있다`).toBeGreaterThanOrEqual(0);
      from = at + line.length;
    }
    expect(within(ticket).getByRole('img', { name: '입장 QR 코드' })).toBeInTheDocument();
  });

  it('매수는 좌석 수이고, 좌석은 API가 준 순서대로 표시 이름을 쉼표로 잇는다', async () => {
    await openPage(
      PAGE_PATH,
      detail({
        seats: [
          aSeatRef({ id: 102, row: 'A', number: 2 }),
          aSeatRef({ id: 103, row: 'A', number: 3 }),
          aSeatRef({ id: 201, row: 'B', number: 1 }),
        ],
        amount: 90000,
      }),
    );

    const ticket = page().getByRole('article');
    expect(ticket).toHaveTextContent('매수 3매');
    expect(ticket).toHaveTextContent('좌석 A2, A3, B1');
    expect(ticket).toHaveTextContent('금액 90,000원');
  });

  it('카드 밑에 버튼 "예매 취소"·"좌석 보기"·"선물하기"를 두고, 그 아래에 안내 문구 네 줄(선물 안내 포함)을 늘 보여 준다', async () => {
    await openPage();

    const buttons = page().getAllByRole('button');
    expect(buttons.map((button) => button.textContent)).toEqual(['예매 취소', '좌석 보기', '선물하기']);
    const guide = page().getByRole('list');
    expect(within(guide).getAllByRole('listitem').map((item) => item.textContent)).toEqual(GUIDE);
    // 카드 → 버튼 → 안내 목록 순서다.
    const ticket = page().getByRole('article');
    expect(ticket.compareDocumentPosition(buttons[0]) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(buttons[2].compareDocumentPosition(guide) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it.each([
    ['posterUrl의 포스터', '/posters/attic-seagull.svg', '/posters/attic-seagull.svg'],
    ['posterUrl이 null이면 기본 이미지', null, DEFAULT_POSTER_URL],
  ])('카드 뒤 흐린 배경은 %s를 대체 글 없이(꾸밈 그림) 쓴다', async (_name, posterUrl, shown) => {
    await openPage(PAGE_PATH, detail({ performance: { ...performance, posterUrl } }));

    expectDecorativePoster(screen.getByRole('main'), shown);
  });

  it('포스터를 불러오지 못하면 기본 이미지로 바꾼다', async () => {
    await openPage(PAGE_PATH, detail({ performance: { ...performance, posterUrl: '/posters/no-such-file.svg' } }));
    const main = screen.getByRole('main');

    fireEvent.error(posterIn(main));

    expectDecorativePoster(main, DEFAULT_POSTER_URL);
  });

  it('응답을 받기 전에는 "불러오는 중입니다."를 보여 주고 카드·버튼은 보여 주지 않으며, 받으면 지운다', async () => {
    saveAccessToken('token-1');
    const { open, opened } = gate();
    server.use(
      http.get(RESERVATION_PATH, async () => {
        await opened;
        return HttpResponse.json(detail());
      }),
    );
    renderApp(PAGE_PATH);

    expect(await page().findByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(page().getByRole('heading', { level: 1, name: '예매 상세' })).toBeInTheDocument();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    expect(page().queryByRole('button')).not.toBeInTheDocument();

    open();

    expect(await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(page().queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
  });

  it('예매가 404 NOT_FOUND(없는 예매, 다른 사용자의 예매, 취소한 예매)면 안내 문구와 "내 예매" 링크만 보여 주고 카드·버튼·안내 목록은 보여 주지 않는다', async () => {
    saveAccessToken('token-1');
    server.use(reservationDetailHandler(detail({ id: 6 })), reservationsHandler([]));
    const { router, user } = renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    expect(page().queryByRole('button')).not.toBeInTheDocument();
    expect(page().queryByRole('list')).not.toBeInTheDocument();
    const link = page().getByRole('link', { name: '내 예매' });
    expect(link).toHaveAttribute('href', '/reservations');

    await user.click(link);

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), MESSAGE.INVALID_INPUT],
    ['code 없는 500', () => new HttpResponse('oops', { status: 500 }), MESSAGE.INTERNAL_ERROR],
    ['응답 없음(네트워크 오류)', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])('예매가 %s면 문구만 보여 준다(링크·카드·버튼 없음)', async (_name, respond, message) => {
    saveAccessToken('token-1');
    server.use(http.get(RESERVATION_PATH, respond));
    renderApp(PAGE_PATH);

    expect(await page().findByRole('alert')).toHaveTextContent(message);
    expect(page().queryByRole('link')).not.toBeInTheDocument();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    expect(page().queryByRole('button')).not.toBeInTheDocument();
  });

  it('R6: 로그인하지 않고 예매 상세 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 예매 상세 화면으로 돌아온다(실제 경로)', async () => {
    server.use(reservationDetailHandler(detail()));
    const { router, user } = renderApp(PAGE_PATH);

    expect(router.state.location.pathname).toBe('/login');
    expect(screen.queryByRole('heading', { name: '예매 상세' })).not.toBeInTheDocument();

    await login(user);

    expect(await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
  });

  it('R6: 예매 상세·예매 취소 요청에 저장된 토큰을 Bearer로 붙인다', async () => {
    saveAccessToken('token-1');
    let detailAuthorization: string | null = 'not-called';
    server.use(
      http.get(RESERVATION_PATH, ({ request }) => {
        detailAuthorization = request.headers.get('Authorization');
        return HttpResponse.json(detail());
      }),
      reservationsHandler([]),
    );
    const requests = cancels(noContent);
    const { user } = renderApp(PAGE_PATH);
    await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' });

    const dialog = await openConfirm(user);
    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    await page().findByRole('heading', { level: 1, name: '내 예매' });
    expect(detailAuthorization).toBe('Bearer token-1');
    expect(requests.map((request) => request.authorization)).toEqual(['Bearer token-1']);
  });
});

describe('예매 상세 화면: "예매 취소" 버튼(cancellation)', () => {
  it('R9: cancellation이 AVAILABLE이면 "예매 취소"를 누를 수 있고 안내 문구는 없다', async () => {
    await openPage();

    expect(cancelButton()).toBeEnabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();
  });

  it('R9: cancellation이 ON_SITE면 "예매 취소"는 남기되 누를 수 없고 현장 취소 안내를 보여 주며, "좌석 보기"·"선물하기"는 누를 수 있다', async () => {
    await openPage(PAGE_PATH, detail({ cancellation: 'ON_SITE' }));

    expect(cancelButton()).toBeDisabled();
    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.ON_SITE);
    expect(seatViewButton()).toBeEnabled();
    expect(giftButton()).toBeEnabled();
  });

  it('R7: cancellation이 CLOSED면 "예매 취소"·"선물하기"는 남기되 누를 수 없고 "시작한 공연은 취소하거나 선물할 수 없습니다."를 보여 주며, "좌석 보기"는 열 수 있다', async () => {
    // 기기 시계로는 시작 전이어도 서버가 CLOSED라고 했으면 그대로 따른다.
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-01T00:00:00Z'));
    const { user } = await openPage(PAGE_PATH, detail({ cancellation: 'CLOSED' }));

    expect(cancelButton()).toBeDisabled();
    expect(giftButton()).toBeDisabled();
    expect(page().getByRole('alert')).toHaveTextContent(MESSAGE.CLOSED);
    expect(page().queryByText(MESSAGE.PERFORMANCE_STARTED)).not.toBeInTheDocument();

    await user.click(seatViewButton());

    expect(await screen.findByRole('dialog', { name: '좌석 보기' })).toBeInTheDocument();
  });

  it('R9: 화면은 기기 시계로 마감을 판단하지 않는다. 기기 시계로 공연이 시작했어도 cancellation이 AVAILABLE이면 "예매 취소"로 확인 창을 연다', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-20T11:00:00Z'));
    const { user } = await openPage();

    expect(cancelButton()).toBeEnabled();
    expect(page().queryByRole('alert')).not.toBeInTheDocument();

    await openConfirm(user);
  });
});

describe('예매 상세 화면: 확인 창', () => {
  it('R9: "예매 취소"를 누르면 앱 안의 확인 창에 공연 제목, 일시·장소, 좌석, 환불 금액과 "닫기"·"예매 취소"를 보여 주고, 아직 요청을 보내지 않는다', async () => {
    const { user } = await openPage();
    const requests = cancels(noContent);

    const dialog = await openConfirm(user);

    expect(dialog.getByRole('heading', { name: CONFIRM_TITLE })).toBeInTheDocument();
    expect(dialog.getByText('작은 방의 햄릿')).toBeInTheDocument();
    expect(dialog.getByText('2026. 12. 20.(일) 19:00 · 대학로 커튼홀')).toBeInTheDocument();
    expect(dialog.getByText('좌석 A1, A4')).toBeInTheDocument();
    expect(dialog.getByText('환불 금액 60,000원')).toBeInTheDocument();
    expect(dialog.getAllByRole('button').map((button) => button.textContent)).toEqual(['닫기', '예매 취소']);
    expect(screen.getByRole('dialog')).toHaveAttribute('aria-modal', 'true');
    // 되돌리기 쉬운 쪽('닫기')에 초점을 둔다.
    expect(dialog.getByRole('button', { name: '닫기' })).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('R9: 확인 창의 "닫기"는 요청 없이 창만 닫고, 초점을 "예매 취소" 버튼으로 돌려준다', async () => {
    const { user } = await openPage();
    const requests = cancels(noContent);
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '닫기' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('확인 창은 Esc로 닫고(요청 없음), 열려 있는 동안 Tab으로 초점이 창 밖으로 나가지 않는다', async () => {
    const { user } = await openPage();
    const requests = cancels(noContent);
    const dialog = await openConfirm(user);
    const close = dialog.getByRole('button', { name: '닫기' });
    const confirm = dialog.getByRole('button', { name: '예매 취소' });

    await user.tab();
    expect(confirm).toHaveFocus();
    await user.tab();
    expect(close).toHaveFocus();
    await user.tab({ shift: true });
    expect(confirm).toHaveFocus();

    await user.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('R9: 창의 "예매 취소"가 확인 창이 보여 준 좌석 { seatIds }를 담은 취소 요청을 보내고, 204면 창을 닫고 내 예매로 지금 기록을 바꿔(replace) 옮긴다', async () => {
    const { router, user } = await openPage(['/', PAGE_PATH]);
    const requests = cancels(noContent);
    server.use(reservationsHandler([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })]), worksHandler([]));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(requests).toEqual([{ reservationId: '5', authorization: 'Bearer token-1', body: JSON.stringify({ seatIds: [101, 104] }) }]);
    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();

    // 뒤로가기는 취소한 예매의 상세가 아니라 그 앞 화면으로 간다.
    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/');
  });

  it('R9: 취소 요청 중에는 확인 창의 두 버튼을 누를 수 없고 "예매를 취소하는 중입니다."를 보여 주며 Esc로도 닫히지 않고, 두 번 눌러도 요청은 한 번만 간다', async () => {
    const { user } = await openPage();
    const { open, opened } = gate();
    const requests = cancels(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    const dialog = await openConfirm(user);

    await user.dblClick(dialog.getByRole('button', { name: '예매 취소' }));

    await waitFor(() => expect(dialog.getByRole('button', { name: '예매 취소' })).toBeDisabled());
    expect(dialog.getByRole('button', { name: '닫기' })).toBeDisabled();
    expect(dialog.getByRole('status')).toHaveTextContent('예매를 취소하는 중입니다.');

    await user.keyboard('{Escape}');
    expect(screen.getByRole('dialog', { name: CONFIRM_TITLE })).toBeInTheDocument();

    open();

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.INTERNAL_ERROR);
    expect(requests).toHaveLength(1);
  });

  it('R9: 버튼이 막히기 전(다시 그리기 전)에 두 번 눌려도 취소 요청은 한 번만 간다', async () => {
    const { user } = await openPage();
    const { open, opened } = gate();
    const requests = cancels(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    const dialog = await openConfirm(user);
    const confirm = dialog.getByRole('button', { name: '예매 취소' });

    // 한 번의 act 안에서 두 번 눌러, 두 번째 클릭이 아직 막히지 않은 버튼에 닿게 한다.
    act(() => {
      confirm.click();
      confirm.click();
    });
    await waitFor(() => expect(requests).toHaveLength(1));
    open();

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.INTERNAL_ERROR);
    expect(requests).toHaveLength(1);
  });

  it('R9: 취소 요청 중에 화면을 떠나는 것은 막지 않고, 떠난 뒤 204가 오면 화면을 옮기지 않는다(결정 0132)', async () => {
    const { router, user } = await openPage(['/', PAGE_PATH]);
    server.use(worksHandler([]));
    const { open, opened } = gate();
    const requests = cancels(async () => {
      await opened;
      return noContent();
    });
    const dialog = await openConfirm(user);
    await user.click(dialog.getByRole('button', { name: '예매 취소' }));
    await waitFor(() => expect(requests).toHaveLength(1));

    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/');
    expect(await page().findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    open();
    await act(() => settleRequests());

    expect(router.state.location.pathname).toBe('/');
    expect(router.state.historyAction).toBe('POP');
  });
});

describe('예매 상세 화면: 취소 응답별 처리', () => {
  it('R7: 취소 응답이 409 PERFORMANCE_STARTED면 확인 창을 닫고 CLOSED와 같이 보여 주며(두 버튼을 누를 수 없음) "이미 시작된 공연이라 예매할 수 없습니다."는 보여 주지 않는다', async () => {
    const { user } = await openPage();
    const requests = cancels(() => problem(409, 'PERFORMANCE_STARTED'));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.CLOSED);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeDisabled();
    expect(giftButton()).toBeDisabled();
    expect(screen.queryByText(MESSAGE.PERFORMANCE_STARTED)).not.toBeInTheDocument();
    expect(seatViewButton()).toBeEnabled();
    // 누를 수 없게 된 '예매 취소' 대신 안내 문구로 초점을 옮긴다.
    await waitFor(() => expect(page().getByRole('alert')).toHaveFocus());
    expect(requests).toHaveLength(1);
  });

  it('R9: 취소 응답이 409 CANCEL_DEADLINE_PASSED면 확인 창을 닫고 ON_SITE와 같이 보여 준다(버튼을 누를 수 없고 현장 취소 안내)', async () => {
    const { user } = await openPage();
    const requests = cancels(() => problem(409, 'CANCEL_DEADLINE_PASSED'));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.ON_SITE);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeDisabled();
    expect(seatViewButton()).toBeEnabled();
    expect(giftButton()).toBeEnabled();
    // 누를 수 없게 된 '예매 취소' 대신 안내 문구로 초점을 옮긴다.
    await waitFor(() => expect(page().getByRole('alert')).toHaveFocus());
    expect(requests).toHaveLength(1);
  });

  it('R9: 취소 응답이 402 REFUND_FAILED면 확인 창을 닫고 문구를 보여 주며, 다시 "예매 취소"를 누르면 문구를 지우고 다시 취소할 수 있다', async () => {
    const { router, user } = await openPage();
    const requests = cancels(() => problem(402, 'REFUND_FAILED'), noContent);
    server.use(reservationsHandler([]));
    let dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.REFUND_FAILED);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeEnabled();
    await waitFor(() => expect(cancelButton()).toHaveFocus());

    dialog = await openConfirm(user);

    expect(page().queryByRole('alert')).not.toBeInTheDocument();

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(requests).toHaveLength(2);
  });

  it('R9: 취소 응답이 502 PAYMENT_GATEWAY_ERROR(토스 결제 취소의 결과 모름)면 확인 창을 닫고 그 문구를 보여 주며, 예매 상세에 머물러 다시 취소할 수 있다', async () => {
    const { router, user } = await openPage();
    const requests = cancels(() => problem(502, 'PAYMENT_GATEWAY_ERROR'), noContent);
    server.use(reservationsHandler([]));
    let dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.PAYMENT_GATEWAY_ERROR);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
    expect(cancelButton()).toBeEnabled();

    dialog = await openConfirm(user);
    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(requests).toHaveLength(2);
  });

  it('취소 응답이 404 NOT_FOUND면 확인 창을 닫고 문구와 "내 예매" 링크를 보여 준다', async () => {
    const { router, user } = await openPage();
    cancels(() => problem(404, 'NOT_FOUND'));
    server.use(reservationsHandler([]));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    const link = page().getByRole('link', { name: '내 예매' });
    expect(link).toHaveAttribute('href', '/reservations');

    await user.click(link);

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), MESSAGE.INVALID_INPUT],
    ['code 없는 500', () => new HttpResponse('oops', { status: 500 }), MESSAGE.INTERNAL_ERROR],
    ['code 없는 502', () => new HttpResponse('Bad Gateway', { status: 502 }), MESSAGE.NO_RESPONSE],
    ['응답 없음(네트워크 오류)', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])(
    'R9: 취소 응답이 %s면 확인 창을 닫고 문구를 보여 주며, 다시 "예매 취소"를 누르면 문구를 지우고 다시 보낼 수 있다',
    async (_name, respond, message) => {
      const { router, user } = await openPage();
      const requests = cancels(respond, noContent);
      server.use(reservationsHandler([]));
      let dialog = await openConfirm(user);

      await user.click(dialog.getByRole('button', { name: '예매 취소' }));

      expect(await page().findByRole('alert')).toHaveTextContent(message);
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
      expect(page().queryByRole('link', { name: '내 예매' })).not.toBeInTheDocument();
      expect(cancelButton()).toBeEnabled();
      await waitFor(() => expect(cancelButton()).toHaveFocus());

      dialog = await openConfirm(user);

      expect(page().queryByRole('alert')).not.toBeInTheDocument();

      await user.click(dialog.getByRole('button', { name: '예매 취소' }));

      expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/reservations');
      expect(requests).toHaveLength(2);
    },
  );

  it('R6: 취소 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 예매 상세로 돌아온다', async () => {
    saveAccessToken('expired-token');
    server.use(
      // 상세는 어느 토큰이든 주고, 취소는 다시 로그인한 토큰만 받는다(만료된 토큰).
      reservationDetailHandler(detail()),
      http.post('/api/reservations/:reservationId/cancel', ({ request }) =>
        request.headers.get('Authorization') === 'Bearer new-token' ? noContent() : problem(401, 'AUTH_REQUIRED'),
      ),
    );
    const { router, user } = renderApp(PAGE_PATH);
    await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' });
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByRole('alert')).toHaveTextContent('로그인이 필요합니다.');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(getAccessToken()).toBeNull();

    await login(user, 'new-token');

    expect(await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
  });
});

describe('예매 상세 화면: 좌석 보기', () => {
  it('"좌석 보기"를 누르면 창에 "무대", seatMap 격자(격자 위치대로), 범례 "내 좌석"을 보여 주고, 내 좌석만 "{표시 이름} 내 좌석"으로 강조하며 좌석은 누를 수 없다', async () => {
    const { user } = await openPage();

    await user.click(seatViewButton());

    const dialog = within(await screen.findByRole('dialog', { name: '좌석 보기' }));
    expect(screen.getByRole('dialog')).toHaveAttribute('aria-modal', 'true');
    expect(dialog.getByText('무대')).toBeInTheDocument();
    const grid = within(dialog.getByRole('group', { name: '좌석' }));
    const expected: Array<[string, number, number]> = [
      ['A1 내 좌석', 1, 1],
      ['A2', 1, 2],
      ['A3', 1, 4],
      ['A4 내 좌석', 1, 5],
      ['B1', 2, 1],
      ['B2', 2, 2],
    ];
    expect(grid.getAllByRole('img')).toHaveLength(expected.length);
    for (const [name, gridRow, gridColumn] of expected) {
      const seat = grid.getByRole('img', { name });
      expect(seat).toHaveTextContent(name.split(' ')[0]);
      expect(seat).toHaveStyle({ gridRow: String(gridRow), gridColumn: String(gridColumn) });
    }
    expect(within(dialog.getByRole('list')).getAllByRole('listitem').map((item) => item.textContent)).toEqual(['내 좌석']);
    // 누를 수 있는 것은 '닫기'뿐이다.
    expect(dialog.getAllByRole('button').map((button) => button.textContent)).toEqual(['닫기']);
    expect(dialog.getByRole('button', { name: '닫기' })).toHaveFocus();
  });

  it('좌석 보기 창은 "닫기"·Esc로 닫고 초점을 "좌석 보기" 버튼으로 돌려준다', async () => {
    const { user } = await openPage();

    await user.click(seatViewButton());
    await user.click(within(await screen.findByRole('dialog', { name: '좌석 보기' })).getByRole('button', { name: '닫기' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(seatViewButton()).toHaveFocus();

    await user.click(seatViewButton());
    await screen.findByRole('dialog', { name: '좌석 보기' });
    await user.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(seatViewButton()).toHaveFocus();
  });
});

describe('예매 상세 화면: 버튼과 안내(cancellation, giftedBy)', () => {
  it.each([
    ['AVAILABLE', null, true, true, []],
    ['AVAILABLE', SENDER, true, false, [MESSAGE.REGIFT]],
    ['ON_SITE', null, false, true, [MESSAGE.ON_SITE]],
    ['ON_SITE', SENDER, false, false, [MESSAGE.ON_SITE, MESSAGE.REGIFT]],
    ['CLOSED', null, false, false, [MESSAGE.CLOSED]],
    ['CLOSED', SENDER, false, false, [MESSAGE.CLOSED]],
  ] as const)(
    'R10: cancellation %s, giftedBy %s면 "예매 취소" 누를 수 있음 %s, "선물하기" 누를 수 있음 %s, 버튼 아래 안내는 %j이고 "좌석 보기"는 늘 누를 수 있다',
    async (cancellation, giftedBy, cancelEnabled, giftEnabled, lines) => {
      await openPage(PAGE_PATH, detail({ cancellation, giftedBy }));

      expect(cancelButton()).toHaveProperty('disabled', !cancelEnabled);
      expect(giftButton()).toHaveProperty('disabled', !giftEnabled);
      expect(seatViewButton()).toBeEnabled();
      if (lines.length === 0) {
        expect(page().queryByRole('alert')).not.toBeInTheDocument();
      } else {
        expectAlertLines([...lines]);
      }
    },
  );

  it('R10: 선물받은 예매면 티켓 카드의 예매번호 아래(공연 제목 위)에 "{보낸 사람 닉네임}님이 보낸 선물"을 보여 준다', async () => {
    await openPage(PAGE_PATH, detail({ giftedBy: SENDER }));

    const text = page().getByRole('article', { name: '작은 방의 햄릿' }).textContent ?? '';
    const number = text.indexOf('2026-1201-4839-2071');
    const tag = text.indexOf(`${SENDER}님이 보낸 선물`);
    const title = text.indexOf('작은 방의 햄릿');
    expect(number).toBeGreaterThanOrEqual(0);
    expect(tag).toBeGreaterThan(number);
    expect(title).toBeGreaterThan(tag);
  });

  it('R10: 선물받지 않은 예매의 티켓 카드에는 "…님이 보낸 선물"이 없다', async () => {
    await openPage();

    expect(page().queryByText(/님이 보낸 선물/)).not.toBeInTheDocument();
  });

  it('R10: 화면은 기기 시계로 선물할 수 있는지 판단하지 않는다. 기기 시계로 공연이 시작했어도 cancellation이 AVAILABLE이고 giftedBy가 null이면 "선물하기"로 선물 창을 연다', async () => {
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-20T11:00:00Z'));
    const { user } = await openPage();

    expect(giftButton()).toBeEnabled();

    await openGift(user);
  });
});

describe('예매 상세 화면: 선물 창 1단계(닉네임, 1석 예매라 좌석 자리 없음)', () => {
  it('R10: "선물하기"를 누르면 앱 안의 창 "예매 선물하기"에 빈 "받는 분 닉네임" 칸(안내 "한글·영문·숫자 2~10자")과 "닫기"·"다음"을 보여 주고, 1석 예매라 좌석 자리가 없으며 초점은 칸이고 요청을 보내지 않는다', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    const requests = gifts(noContent);

    const dialog = await openGift(user);

    expect(screen.getByRole('dialog')).toHaveAttribute('aria-modal', 'true');
    expect(dialog.getByRole('heading', { name: GIFT_TITLE })).toBeInTheDocument();
    const input = nicknameInput();
    expect(input).toHaveValue('');
    expect(input).toHaveFocus();
    expect(input).toHaveAccessibleDescription(NICKNAME_HINT);
    expect(input).not.toHaveAttribute('aria-invalid');
    expect(dialog.getAllByRole('button').map((button) => button.textContent)).toEqual(['닫기', '다음']);
    expect(dialog.queryByRole('group')).not.toBeInTheDocument();
    expect(dialog.queryByText(SPLIT_NOT_ALLOWED)).not.toBeInTheDocument();
    expect(requests).toEqual([]);
  });

  it('R10: 빈칸으로 "다음"을 누르면 안내 글자 아래에 "받는 분 닉네임을 입력해 주세요."를 보여 주고 요청 없이 1단계에 머물며 초점은 칸이다', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    const requests = gifts(noContent);
    const dialog = await openGift(user);

    await user.click(dialog.getByRole('button', { name: '다음' }));

    expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
    expect(nicknameInput()).toHaveAttribute('aria-invalid', 'true');
    expect(nicknameInput()).toHaveAccessibleDescription(`${NICKNAME_HINT} ${NICKNAME_REQUIRED}`);
    expect(nicknameInput()).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it.each([
    ['1자', '밥'],
    ['11자', '가나다라마바사아자차카'],
    ['공백', '밥 밥'],
    ['특수문자', '밥!'],
    ['자음만', 'ㅋㅋ'],
  ])(
    'R10: 닉네임 규칙에 맞지 않으면(%s) "다음"을 눌러도 요청 없이 1단계에 머물고 안내 글자를 오류로 바꾸며 초점은 칸이다',
    async (_name, nickname) => {
      const { user } = await openPage(PAGE_PATH, oneSeat());
      const requests = gifts(noContent);
      const dialog = await openGift(user);
      await user.type(nicknameInput(), nickname);

      await user.click(dialog.getByRole('button', { name: '다음' }));

      expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
      expect(nicknameInput()).toHaveAttribute('aria-invalid', 'true');
      // 따로 문구를 더하지 않고 안내 글자 자체가 오류가 된다(회원가입의 닉네임 칸과 같다).
      expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
      expect(nicknameInput()).toHaveFocus();
      expect(requests).toEqual([]);
    },
  );

  it('R10: "다음"을 누르기 전에는 검사하지 않는다(규칙에 맞지 않게 입력하고 칸을 떠나도 오류가 없다)', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    await openGift(user);

    await user.type(nicknameInput(), '밥!');
    await user.tab();

    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
    expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
  });

  it('R10: 문구가 뜬 뒤에는 칸을 고치는 동안 다시 검사해, 틀리면 문구를 바꾸고 맞으면 문구가 사라진다', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    const dialog = await openGift(user);
    await user.click(dialog.getByRole('button', { name: '다음' }));
    expect(nicknameInput()).toHaveAccessibleDescription(`${NICKNAME_HINT} ${NICKNAME_REQUIRED}`);

    await user.type(nicknameInput(), '밥');

    expect(nicknameInput()).toHaveAttribute('aria-invalid', 'true');
    expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);

    await user.type(nicknameInput(), '밥');

    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
    expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
  });

  it('R10: 닉네임 칸에서 Enter를 누르면 "다음"을 누른 것과 같다', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    await openGift(user);

    await user.type(nicknameInput(), '밥밥{Enter}');

    expect(await screen.findByRole('dialog', { name: '밥밥님에게 선물할까요?' })).toBeInTheDocument();
  });

  it('R10: "닫기"는 요청 없이 창을 닫고 초점을 "선물하기"로 돌려주며, 다시 열면 빈 칸의 1단계부터다', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    const requests = gifts(noContent);
    const dialog = await openGift(user);
    await user.click(dialog.getByRole('button', { name: '다음' }));
    await user.type(nicknameInput(), '밥');

    await user.click(dialog.getByRole('button', { name: '닫기' }));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(giftButton()).toHaveFocus();

    await openGift(user);

    expect(nicknameInput()).toHaveValue('');
    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
    expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
    expect(nicknameInput()).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('선물 창 1단계는 Esc로 닫고(요청 없음), 열려 있는 동안 Tab으로 초점이 창 밖으로 나가지 않는다', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    const requests = gifts(noContent);
    const dialog = await openGift(user);
    const input = nicknameInput();
    const close = dialog.getByRole('button', { name: '닫기' });
    const next = dialog.getByRole('button', { name: '다음' });

    await user.tab();
    expect(close).toHaveFocus();
    await user.tab();
    expect(next).toHaveFocus();
    await user.tab();
    expect(input).toHaveFocus();
    await user.tab({ shift: true });
    expect(next).toHaveFocus();

    await user.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(giftButton()).toHaveFocus();
    expect(requests).toEqual([]);
  });
});

describe('예매 상세 화면: 선물 창 2단계', () => {
  it('R10: 좌석을 모두 고르고 규칙에 맞는 닉네임으로 "다음"을 누르면 요청 없이 2단계 "봄날님에게 선물할까요?"에 공연 제목, 일시·장소, "보내는 좌석"(내게 남는 좌석 줄 없음), 안내 두 줄과 "이전"·"선물하기"를 보여 주고, 초점은 "이전"이다', async () => {
    const { user } = await openPage();
    const requests = gifts(noContent);

    const dialog = await openGiftConfirm(user, '봄날');

    expect(dialog.getByRole('heading', { name: '봄날님에게 선물할까요?' })).toBeInTheDocument();
    expect(dialog.getByText('작은 방의 햄릿')).toBeInTheDocument();
    expect(dialog.getByText('2026. 12. 20.(일) 19:00 · 대학로 커튼홀')).toBeInTheDocument();
    expect(dialog.getByText('보내는 좌석 A1, A4')).toBeInTheDocument();
    expect(dialog.queryByText(/내게 남는 좌석/)).not.toBeInTheDocument();
    for (const line of GIFT_GUIDE) expect(dialog.getByText(line)).toBeInTheDocument();
    expect(dialog.queryByRole('textbox')).not.toBeInTheDocument();
    expect(dialog.getAllByRole('button').map((button) => button.textContent)).toEqual(['이전', '선물하기']);
    expect(dialog.getByRole('button', { name: '이전' })).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('R10: "이전"은 고른 좌석과 입력한 닉네임을 그대로 둔 1단계로 돌아가고 초점은 닉네임 칸이다', async () => {
    const { user } = await openPage();
    const requests = gifts(noContent);
    const dialog = await openGiftConfirm(user, '밥밥', ['A4']);

    await user.click(dialog.getByRole('button', { name: '이전' }));

    expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
    expect(seatButton('A1')).toHaveAttribute('aria-pressed', 'false');
    expect(seatButton('A4')).toHaveAttribute('aria-pressed', 'true');
    expect(nicknameInput()).toHaveValue('밥밥');
    expect(nicknameInput()).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('선물 창 2단계도 Esc로 닫고(요청 없음) 초점을 "선물하기"로 돌려주며, Tab이 창 밖으로 나가지 않는다', async () => {
    const { user } = await openPage();
    const requests = gifts(noContent);
    const dialog = await openGiftConfirm(user);
    const back = dialog.getByRole('button', { name: '이전' });
    const send = dialog.getByRole('button', { name: '선물하기' });

    await user.tab();
    expect(send).toHaveFocus();
    await user.tab();
    expect(back).toHaveFocus();
    await user.tab({ shift: true });
    expect(send).toHaveFocus();

    await user.keyboard('{Escape}');

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(giftButton()).toHaveFocus();
    expect(requests).toEqual([]);

    await openGift(user);

    expect(nicknameInput()).toHaveValue('');
  });
});

describe('예매 상세 화면: 선물 요청', () => {
  it('R10: 좌석을 모두 고른 통째 선물은 창의 "선물하기"가 { recipientNickname, seatIds }를 저장된 토큰과 함께 보내고, 204면 창을 닫고 내 예매로 지금 기록을 바꿔(replace) 옮긴다', async () => {
    const { router, user } = await openPage(['/', PAGE_PATH]);
    const requests = gifts(noContent);
    server.use(reservationsHandler([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })]), worksHandler([]));
    const dialog = await openGiftConfirm(user, '봄날');

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(requests).toEqual([
      {
        reservationId: '5',
        authorization: 'Bearer token-1',
        contentType: 'application/json',
        body: JSON.stringify({ recipientNickname: '봄날', seatIds: [101, 104] }),
      },
    ]);
    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();

    // 뒤로가기는 선물한 예매의 상세(이제 404)가 아니라 그 앞 화면으로 간다.
    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/');
  });

  it('R10: 2단계 제목과 선물 요청의 받는 분 닉네임은 입력을 NFC로 바꾼 값이다', async () => {
    const { user } = await openPage();
    const requests = gifts(noContent);
    server.use(reservationsHandler([]));
    // '밥'을 풀어 쓴(NFD) 입력
    const dialog = await openGiftConfirm(user, 'Bob밥');

    expect(dialog.getByRole('heading', { name: 'Bob밥님에게 선물할까요?' })).toBeInTheDocument();

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    await page().findByRole('heading', { level: 1, name: '내 예매' });
    expect(recipientsOf(requests)).toEqual(['Bob밥']);
  });

  it('R10: 선물 요청 중에는 창의 두 버튼을 누를 수 없고 "예매를 선물하는 중입니다."를 보여 주며 Esc로도 닫히지 않고, 두 번 눌러도 요청은 한 번만 간다', async () => {
    const { user } = await openPage();
    const { open, opened } = gate();
    const requests = gifts(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    const dialog = await openGiftConfirm(user);

    await user.dblClick(dialog.getByRole('button', { name: '선물하기' }));

    await waitFor(() => expect(dialog.getByRole('button', { name: '선물하기' })).toBeDisabled());
    expect(dialog.getByRole('button', { name: '이전' })).toBeDisabled();
    expect(dialog.getByRole('status')).toHaveTextContent('예매를 선물하는 중입니다.');

    await user.keyboard('{Escape}');
    expect(screen.getByRole('dialog', { name: '봄날님에게 선물할까요?' })).toBeInTheDocument();

    open();

    expect(await dialog.findByRole('alert')).toHaveTextContent(MESSAGE.INTERNAL_ERROR);
    expect(requests).toHaveLength(1);
  });

  it('R10: 버튼이 막히기 전(다시 그리기 전)에 두 번 눌려도 선물 요청은 한 번만 간다', async () => {
    const { user } = await openPage();
    const { open, opened } = gate();
    const requests = gifts(async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    const dialog = await openGiftConfirm(user);
    const send = dialog.getByRole('button', { name: '선물하기' });

    // 한 번의 act 안에서 두 번 눌러, 두 번째 클릭이 아직 막히지 않은 버튼에 닿게 한다.
    act(() => {
      send.click();
      send.click();
    });
    await waitFor(() => expect(requests).toHaveLength(1));
    open();

    expect(await dialog.findByRole('alert')).toHaveTextContent(MESSAGE.INTERNAL_ERROR);
    expect(requests).toHaveLength(1);
  });

  it('R10: 선물 요청 중에 화면을 떠나는 것은 막지 않고, 떠난 뒤 204가 오면 화면을 옮기지 않는다(결정 0132)', async () => {
    const { router, user } = await openPage(['/', PAGE_PATH]);
    server.use(worksHandler([]));
    const { open, opened } = gate();
    const requests = gifts(async () => {
      await opened;
      return noContent();
    });
    const dialog = await openGiftConfirm(user);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await waitFor(() => expect(requests).toHaveLength(1));

    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/');
    expect(await page().findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    open();
    await act(() => settleRequests());

    expect(router.state.location.pathname).toBe('/');
    expect(router.state.historyAction).toBe('POP');
  });

  it('R6: 선물 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 예매 상세로 돌아온다', async () => {
    saveAccessToken('expired-token');
    server.use(
      // 상세는 어느 토큰이든 주고, 선물은 다시 로그인한 토큰만 받는다(만료된 토큰).
      reservationDetailHandler(detail()),
      http.post('/api/reservations/:reservationId/gift', ({ request }) =>
        request.headers.get('Authorization') === 'Bearer new-token' ? noContent() : problem(401, 'AUTH_REQUIRED'),
      ),
    );
    const { router, user } = renderApp(PAGE_PATH);
    await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' });
    const dialog = await openGiftConfirm(user);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByRole('alert')).toHaveTextContent('로그인이 필요합니다.');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(getAccessToken()).toBeNull();

    await login(user, 'new-token');

    expect(await page().findByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
  });
});

describe('예매 상세 화면: 선물 응답별 처리', () => {
  it.each([
    ['404 RECIPIENT_NOT_FOUND', () => problem(404, 'RECIPIENT_NOT_FOUND'), MESSAGE.RECIPIENT_NOT_FOUND],
    ['400 GIFT_TO_SELF', () => problem(400, 'GIFT_TO_SELF'), MESSAGE.GIFT_TO_SELF],
    // 내 한도가 아니라 받는 사람의 한도라 7.6 문구('한 공연에서 최대 4석까지…') 대신 선물 창 전용 문구다.
    ['409 HOLD_LIMIT_EXCEEDED', () => problem(409, 'HOLD_LIMIT_EXCEEDED'), MESSAGE.GIFT_HOLD_LIMIT],
  ])(
    'R10: 선물 응답이 %s면 입력을 둔 1단계로 돌아가 칸 아래(안내 글자 아래)에 문구를 보여 주고 초점은 칸이며, 칸을 고치면 문구가 사라진다',
    async (_name, respond, message) => {
      const { user } = await openPage();
      const requests = gifts(respond);
      const dialog = await openGiftConfirm(user, '밥밥');

      await user.click(dialog.getByRole('button', { name: '선물하기' }));

      expect(await screen.findByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
      expect(nicknameInput()).toHaveValue('밥밥');
      expect(nicknameInput()).toHaveAttribute('aria-invalid', 'true');
      expect(nicknameInput()).toHaveAccessibleDescription(`${NICKNAME_HINT} ${message}`);
      await waitFor(() => expect(nicknameInput()).toHaveFocus());
      expect(screen.queryByText(MESSAGE.HOLD_LIMIT_EXCEEDED)).not.toBeInTheDocument();
      expect(page().queryByRole('alert')).not.toBeInTheDocument();
      expect(requests).toHaveLength(1);

      await user.type(nicknameInput(), '밥');

      expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
      expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
    },
  );

  it('R10: HOLD_LIMIT_EXCEEDED 뒤 다른 받는 분으로 다시 "다음"·"선물하기"를 누르면 선물할 수 있다', async () => {
    const { router, user } = await openPage();
    const requests = gifts(() => problem(409, 'HOLD_LIMIT_EXCEEDED'), noContent);
    server.use(reservationsHandler([]));
    let dialog = await openGiftConfirm(user, '밥밥');
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await screen.findByRole('dialog', { name: GIFT_TITLE });

    await user.clear(nicknameInput());
    await user.type(nicknameInput(), '앨리스');
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '다음' }));
    dialog = within(await screen.findByRole('dialog', { name: '앨리스님에게 선물할까요?' }));
    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(recipientsOf(requests)).toEqual(['밥밥', '앨리스']);
  });

  it('R7: 선물 응답이 409 PERFORMANCE_STARTED면 창을 닫고 CLOSED와 같이 보여 주며(두 버튼을 누를 수 없음) "이미 시작된 공연이라 예매할 수 없습니다."는 보여 주지 않는다', async () => {
    const { user } = await openPage();
    const requests = gifts(() => problem(409, 'PERFORMANCE_STARTED'));
    const dialog = await openGiftConfirm(user);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.CLOSED);
    expectAlertLines([MESSAGE.CLOSED]);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(giftButton()).toBeDisabled();
    expect(cancelButton()).toBeDisabled();
    expect(seatViewButton()).toBeEnabled();
    expect(screen.queryByText(MESSAGE.PERFORMANCE_STARTED)).not.toBeInTheDocument();
    // 누를 수 없게 된 '선물하기' 대신 안내 문구로 초점을 옮긴다.
    expect(page().getByRole('alert')).toHaveFocus();
    expect(requests).toHaveLength(1);
  });

  it('R10: 선물 응답이 409 REGIFT_NOT_ALLOWED면 창을 닫고 선물받은 예매처럼 "선물하기"를 막고 다시 선물 안내를 보여 주며, 보낸 사람을 모르므로 "…님이 보낸 선물"은 쓰지 않는다', async () => {
    const { user } = await openPage();
    const requests = gifts(() => problem(409, 'REGIFT_NOT_ALLOWED'));
    const dialog = await openGiftConfirm(user);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.REGIFT);
    expectAlertLines([MESSAGE.REGIFT]);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(giftButton()).toBeDisabled();
    // '예매 취소'는 cancellation대로다.
    expect(cancelButton()).toBeEnabled();
    expect(seatViewButton()).toBeEnabled();
    expect(page().queryByText(/님이 보낸 선물/)).not.toBeInTheDocument();
    // 누를 수 없게 된 '선물하기' 대신 안내 문구로 초점을 옮긴다.
    expect(page().getByRole('alert')).toHaveFocus();
    expect(requests).toHaveLength(1);
  });

  it('R10: ON_SITE에서 선물 응답이 409 REGIFT_NOT_ALLOWED면 현장 취소 안내와 다시 선물 안내 두 줄을 보여 준다', async () => {
    const { user } = await openPage(PAGE_PATH, detail({ cancellation: 'ON_SITE' }));
    gifts(() => problem(409, 'REGIFT_NOT_ALLOWED'));
    const dialog = await openGiftConfirm(user);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expectAlertLines([MESSAGE.ON_SITE, MESSAGE.REGIFT]);
    expect(giftButton()).toBeDisabled();
    expect(cancelButton()).toBeDisabled();
  });

  it('R10: 선물 응답이 404 NOT_FOUND면 창을 닫고 문구와 "내 예매" 링크를 보여 주며, 초점은 "선물하기"로 돌아간다', async () => {
    const { router, user } = await openPage();
    gifts(() => problem(404, 'NOT_FOUND'));
    server.use(reservationsHandler([]));
    const dialog = await openGiftConfirm(user);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(giftButton()).toHaveFocus();
    const link = page().getByRole('link', { name: '내 예매' });
    expect(link).toHaveAttribute('href', '/reservations');

    await user.click(link);

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });

  it('R10: ON_SITE에서 선물 응답이 404 NOT_FOUND면 현장 취소 안내 아래에 문구를 더하고 "내 예매" 링크를 보여 준다', async () => {
    const { user } = await openPage(PAGE_PATH, detail({ cancellation: 'ON_SITE' }));
    gifts(() => problem(404, 'NOT_FOUND'));
    const dialog = await openGiftConfirm(user);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expectAlertLines([MESSAGE.ON_SITE, MESSAGE.NOT_FOUND]);
    expect(page().getByRole('link', { name: '내 예매' })).toHaveAttribute('href', '/reservations');
  });

  it('R10: 선물 응답 404 뒤 다시 "선물하기"를 누르면 이전 응답의 문구와 링크를 지운다', async () => {
    const { user } = await openPage();
    gifts(() => problem(404, 'NOT_FOUND'));
    const dialog = await openGiftConfirm(user);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.NOT_FOUND);

    await openGift(user);

    expect(page().queryByRole('alert')).not.toBeInTheDocument();
    expect(page().queryByRole('link', { name: '내 예매' })).not.toBeInTheDocument();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), MESSAGE.INVALID_INPUT],
    ['code 없는 500', () => new HttpResponse('oops', { status: 500 }), MESSAGE.INTERNAL_ERROR],
    ['code 없는 502', () => new HttpResponse('Bad Gateway', { status: 502 }), MESSAGE.NO_RESPONSE],
    ['응답 없음(네트워크 오류)', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])(
    'R10: 선물 응답이 %s면 창의 2단계에 머물러 버튼 위에 문구를 보여 주고, 다시 "선물하기"를 누르면 문구를 지우고 다시 보낸다',
    async (_name, respond, message) => {
      const { router, user } = await openPage();
      const { open, opened } = gate();
      const requests = gifts(respond, async () => {
        await opened;
        return noContent();
      });
      server.use(reservationsHandler([]));
      const dialog = await openGiftConfirm(user);

      await user.click(dialog.getByRole('button', { name: '선물하기' }));

      const alert = await dialog.findByRole('alert');
      expect(alert).toHaveTextContent(message);
      expect(screen.getByRole('dialog', { name: '봄날님에게 선물할까요?' })).toBeInTheDocument();
      // 문구는 버튼 위에 있다.
      expect(alert.compareDocumentPosition(dialog.getByRole('button', { name: '이전' })) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      expect(dialog.getByRole('button', { name: '선물하기' })).toBeEnabled();
      await waitFor(() => expect(dialog.getByRole('button', { name: '이전' })).toHaveFocus());
      expect(page().queryByRole('alert')).not.toBeInTheDocument();

      await user.click(dialog.getByRole('button', { name: '선물하기' }));

      await waitFor(() => expect(requests).toHaveLength(2));
      expect(dialog.queryByRole('alert')).not.toBeInTheDocument();

      open();

      expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
      expect(router.state.location.pathname).toBe('/reservations');
      expect(recipientsOf(requests)).toEqual(['봄날', '봄날']);
    },
  );

  it('R10: 그 밖의 오류 문구는 "이전"으로 1단계에 갔다가 다시 2단계로 오면 보이지 않는다', async () => {
    const { user } = await openPage();
    gifts(() => problem(500, 'INTERNAL_ERROR'));
    const dialog = await openGiftConfirm(user);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await dialog.findByRole('alert');

    await user.click(dialog.getByRole('button', { name: '이전' }));
    await user.click(within(screen.getByRole('dialog', { name: GIFT_TITLE })).getByRole('button', { name: '다음' }));

    const second = within(await screen.findByRole('dialog', { name: '봄날님에게 선물할까요?' }));
    expect(second.queryByRole('alert')).not.toBeInTheDocument();
  });
});

describe('예매 상세 화면: 선물받은 예매', () => {
  it('R10: 선물받은 예매의 확인 창은 "환불 금액" 줄 아래에 "환불은 결제한 {보낸 사람 닉네임}님에게 됩니다."를 더한다', async () => {
    const { user } = await openPage(PAGE_PATH, detail({ giftedBy: SENDER }));

    const dialog = await openConfirm(user);

    const refund = dialog.getByText('환불 금액 60,000원');
    const payer = dialog.getByText(`환불은 결제한 ${SENDER}님에게 됩니다.`);
    expect(refund.compareDocumentPosition(payer) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(payer.compareDocumentPosition(dialog.getByRole('button', { name: '닫기' })) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('R9: 선물받지 않은 예매의 확인 창에는 환불받는 사람 줄이 없다', async () => {
    const { user } = await openPage();

    const dialog = await openConfirm(user);

    expect(dialog.queryByText(/환불은 결제한/)).not.toBeInTheDocument();
  });

  it('R10: 선물받은 예매의 취소 응답 문구(402)는 다시 선물 안내 아래에 더하고, 다시 "예매 취소"를 누르면 문구만 지운다', async () => {
    const { user } = await openPage(PAGE_PATH, detail({ giftedBy: SENDER }));
    cancels(() => problem(402, 'REFUND_FAILED'));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expectAlertLines([MESSAGE.REGIFT, MESSAGE.REFUND_FAILED]);

    await openConfirm(user);

    expectAlertLines([MESSAGE.REGIFT]);
  });

  it('R10: 선물받은 예매를 취소(204)하면 내 예매로 옮겨 "예매를 취소했습니다. 결제한 {보낸 사람 닉네임}님에게 60,000원이 환불됩니다."를 보여 준다', async () => {
    const { user } = await openPage(PAGE_PATH, detail({ giftedBy: SENDER }));
    cancels(noContent);
    server.use(reservationsHandler([]));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByText(`예매를 취소했습니다. 결제한 ${SENDER}님에게 60,000원이 환불됩니다.`)).toBeInTheDocument();
  });
});

/** A1~A4 4석 예매(120,000원). 나눠 선물할 수 있는 결제다. */
function fourSeats(overrides: Partial<ReservationDetail> = {}): ReservationDetail {
  return detail({
    seats: [
      aSeatRef({ id: 101, row: 'A', number: 1 }),
      aSeatRef({ id: 102, row: 'A', number: 2 }),
      aSeatRef({ id: 103, row: 'A', number: 3 }),
      aSeatRef({ id: 104, row: 'A', number: 4 }),
    ],
    amount: 120000,
    ...overrides,
  });
}

/** A3·A4를 나눠 선물하고 남은 A1·A2 예매(60,000원) */
function remainingA1A2(overrides: Partial<ReservationDetail> = {}): ReservationDetail {
  return detail({ seats: [aSeatRef({ id: 101, row: 'A', number: 1 }), aSeatRef({ id: 102, row: 'A', number: 2 })], amount: 60000, ...overrides });
}

/**
 * 토큰을 저장하고 예매 상세 화면을 연다. 상세 요청을 차례로 responses로 응답한다(마지막 응답을 되풀이).
 * 첫 응답은 그려질 때까지 기다린다. 받은 상세 요청 수를 돌려준다.
 */
async function openPageWith(first: ReservationDetail, ...later: Array<() => Response | Promise<Response>>) {
  saveAccessToken('token-1');
  const responses: Array<() => Response | Promise<Response>> = [() => HttpResponse.json(first), ...later];
  const loads = { count: 0 };
  server.use(
    http.get(RESERVATION_PATH, () => {
      const respond = responses[Math.min(loads.count, responses.length - 1)];
      loads.count += 1;
      return respond();
    }),
  );
  const rendered = renderApp(PAGE_PATH);
  await page().findByRole('heading', { level: 2, name: first.performance.title });
  return { ...rendered, loads };
}

/**
 * 티켓 카드(article)의 글자.
 * 다시 불러온 티켓은 이것에 'A1, A2'가 들었는지로 기다리지 않는다. 지난 4석 티켓('A1, A2, A3, A4')에도 참이라, 다시 불러오기 전에 기다림이 끝난다.
 * 좌석 칸 글자 전체가 'A1, A2'인 요소를 `page().findByText('A1, A2')`로 기다린다(#192).
 */
function ticketText() {
  return page().getByRole('article').textContent ?? '';
}

/** 선물 창 안의 '다음' */
function nextButton() {
  return within(screen.getByRole('dialog')).getByRole('button', { name: '다음' });
}

describe('예매 상세 화면: 선물 창 1단계의 좌석 고르기', () => {
  it('R10: 2석 이상이고 나눠 선물할 수 있는 결제면 닉네임 칸 위에 묶음 "선물할 좌석"과 좌석 버튼(API 순서, 아무것도 고르지 않음)을 두고, 초점은 첫 좌석 버튼이다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    const requests = gifts(noContent);

    await openGift(user);

    const buttons = seatGroup().getAllByRole('button');
    expect(buttons.map((button) => button.textContent)).toEqual(['A1', 'A2', 'A3', 'A4']);
    for (const button of buttons) expect(button).toHaveAttribute('aria-pressed', 'false');
    expect(seatButton('A1')).toHaveFocus();
    // 묶음은 닉네임 칸보다 위다.
    expect(seatButton('A4').compareDocumentPosition(nicknameInput()) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(within(screen.getByRole('dialog')).queryByText(SEAT_REQUIRED)).not.toBeInTheDocument();
    expect(within(screen.getByRole('dialog')).queryByText(SPLIT_NOT_ALLOWED)).not.toBeInTheDocument();
    expect(requests).toEqual([]);
  });

  it('R10: 좌석 버튼을 누르면 고름·풂이 바뀌고 aria-pressed로 알린다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    await openGift(user);

    await user.click(seatButton('A3'));
    expect(seatButton('A3')).toHaveAttribute('aria-pressed', 'true');
    expect(seatButton('A1')).toHaveAttribute('aria-pressed', 'false');

    await user.click(seatButton('A3'));
    expect(seatButton('A3')).toHaveAttribute('aria-pressed', 'false');
  });

  it('R10: 좌석을 고르지 않고 빈 닉네임으로 "다음"을 누르면 묶음 아래 "선물할 좌석을 골라 주세요."와 닉네임 문구를 함께 보여 주고, 요청 없이 1단계에 머물며 초점은 첫 좌석 버튼이다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    const requests = gifts(noContent);
    await openGift(user);

    await user.click(nextButton());

    expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
    expect(within(screen.getByRole('dialog')).getByRole('group', { name: '선물할 좌석' })).toHaveAccessibleDescription(SEAT_REQUIRED);
    expect(nicknameInput()).toHaveAccessibleDescription(`${NICKNAME_HINT} ${NICKNAME_REQUIRED}`);
    expect(seatButton('A1')).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('R10: 닉네임이 맞아도 좌석을 고르지 않으면 "다음"에서 좌석 문구만 보여 주고 초점은 첫 좌석 버튼이다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    await openGift(user);
    await user.type(nicknameInput(), '바다');

    await user.click(nextButton());

    expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
    expect(within(screen.getByRole('dialog')).getByText(SEAT_REQUIRED)).toBeInTheDocument();
    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
    expect(seatButton('A1')).toHaveFocus();
  });

  it('R10: 좌석을 골랐고 닉네임이 틀리면 "다음"에서 닉네임 문구만 보여 주고 초점은 닉네임 칸이다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    await openGift(user);
    await user.click(seatButton('A2'));

    await user.click(nextButton());

    expect(within(screen.getByRole('dialog')).queryByText(SEAT_REQUIRED)).not.toBeInTheDocument();
    expect(nicknameInput()).toHaveAccessibleDescription(`${NICKNAME_HINT} ${NICKNAME_REQUIRED}`);
    expect(nicknameInput()).toHaveFocus();
  });

  it('R10: 좌석 문구는 좌석을 하나 고르면 사라진다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    await openGift(user);
    await user.click(nextButton());
    expect(within(screen.getByRole('dialog')).getByText(SEAT_REQUIRED)).toBeInTheDocument();

    await user.click(seatButton('A2'));

    expect(within(screen.getByRole('dialog')).queryByText(SEAT_REQUIRED)).not.toBeInTheDocument();
    expect(within(screen.getByRole('dialog')).getByRole('group', { name: '선물할 좌석' })).not.toHaveAccessibleDescription();
  });

  it('R10: 2석 이상이어도 나눠 선물할 수 없는 결제면 좌석 버튼 대신 안내를 보여 주고(초점은 닉네임 칸), 모든 좌석을 보낸다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats({ splittable: false }));
    const requests = gifts(noContent);
    server.use(reservationsHandler([]));

    const first = await openGift(user);

    expect(first.queryByRole('group')).not.toBeInTheDocument();
    expect(first.getByText(SPLIT_NOT_ALLOWED)).toBeInTheDocument();
    // 처음 열 때의 안내는 거절이 아니라 읽어 주는 알림(alert)이 아니다.
    expect(first.queryByRole('alert')).not.toBeInTheDocument();
    expect(nicknameInput()).toHaveFocus();

    await user.type(nicknameInput(), '바다');
    await user.click(nextButton());
    const second = within(await screen.findByRole('dialog', { name: '바다님에게 선물할까요?' }));
    expect(second.getByText('보내는 좌석 A1, A2, A3, A4')).toBeInTheDocument();
    expect(second.queryByText(/내게 남는 좌석/)).not.toBeInTheDocument();
    await user.click(second.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(seatIdsOf(requests)).toEqual([[101, 102, 103, 104]]);
  });

  it('R10: 1석 예매는 좌석 자리 없이 2단계에 "보내는 좌석 A1"을 보여 주고 그 좌석을 보낸다(통째 선물)', async () => {
    const { user } = await openPage(PAGE_PATH, oneSeat());
    const requests = gifts(noContent);
    server.use(reservationsHandler([]));

    const dialog = await openGiftConfirm(user, '바다');

    expect(dialog.getByText('보내는 좌석 A1')).toBeInTheDocument();
    expect(dialog.queryByText(/내게 남는 좌석/)).not.toBeInTheDocument();
    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(seatIdsOf(requests)).toEqual([[101]]);
  });

  it('R10: 선물 창의 좌석 버튼은 Tab으로 차례로 가며 Space·Enter로 고르고(Enter가 "다음"을 누르지 않음), Tab은 창 밖으로 나가지 않는다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    const requests = gifts(noContent);
    await openGift(user);
    expect(seatButton('A1')).toHaveFocus();

    await user.tab();
    expect(seatButton('A2')).toHaveFocus();
    await user.keyboard(' ');
    expect(seatButton('A2')).toHaveAttribute('aria-pressed', 'true');
    await user.tab();
    await user.keyboard('{Enter}');
    expect(seatButton('A3')).toHaveAttribute('aria-pressed', 'true');
    expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();
    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');

    await user.tab();
    expect(seatButton('A4')).toHaveFocus();
    await user.tab();
    expect(nicknameInput()).toHaveFocus();
    await user.tab();
    expect(within(screen.getByRole('dialog')).getByRole('button', { name: '닫기' })).toHaveFocus();
    await user.tab();
    expect(nextButton()).toHaveFocus();
    await user.tab();
    expect(seatButton('A1')).toHaveFocus();
    await user.tab({ shift: true });
    expect(nextButton()).toHaveFocus();
    expect(requests).toEqual([]);
  });

  it('R10: 닫았다가 다시 열면 아무 좌석도 고르지 않은 1단계부터이고 초점은 첫 좌석 버튼이다', async () => {
    const { user } = await openPage(PAGE_PATH, fourSeats());
    await openGift(user);
    await user.click(seatButton('A2'));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '닫기' }));

    await openGift(user);

    for (const button of seatGroup().getAllByRole('button')) expect(button).toHaveAttribute('aria-pressed', 'false');
    expect(seatButton('A1')).toHaveFocus();
  });
});

describe('예매 상세 화면: 나눠 선물(일부 좌석)', () => {
  it('R10: 일부를 고르면 2단계에 "보내는 좌석"과 "내게 남는 좌석"을 API 순서로 보여 주고, 요청은 고른 좌석을 API 순서로 보낸다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    const requests = gifts(noContent);

    // 누른 순서와 관계없이 API 순서다.
    const dialog = await openGiftConfirm(user, '바다', ['A4', 'A3']);

    expect(dialog.getByText('보내는 좌석 A3, A4')).toBeInTheDocument();
    expect(dialog.getByText('내게 남는 좌석 A1, A2')).toBeInTheDocument();
    for (const line of GIFT_GUIDE) expect(dialog.getByText(line)).toBeInTheDocument();

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    await waitFor(() => expect(requests).toHaveLength(1));
    expect(JSON.parse(requests[0].body)).toEqual({ recipientNickname: '바다', seatIds: [103, 104] });
  });

  it('R10: 나눠 선물 204면 창을 닫고 상세에 머물러 다시 불러와 남은 좌석·금액을 보여 주고, 버튼 아래에 "바다님에게 A3, A4를 선물했습니다."를 보여 주며 초점은 그 안내다', async () => {
    const { router, user, loads } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    gifts(noContent);
    const dialog = await openGiftConfirm(user, '바다', ['A3', 'A4']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const notice = await page().findByText('바다님에게 A3, A4를 선물했습니다.');
    expect(notice).toHaveAttribute('role', 'status');
    await page().findByText('A1, A2');
    expect(ticketText()).toContain('60,000원');
    expect(ticketText()).toContain('2매');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe(PAGE_PATH);
    expect(loads.count).toBe(2);
    // 안내는 버튼 아래다.
    expect(giftButton().compareDocumentPosition(notice) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(notice).toHaveFocus();
    // 선물한 좌석은 남은 예매에 표시하지 않는다.
    expect(ticketText()).not.toContain('A3');
  });

  it('R10: 나눠 선물 안내의 "을/를"은 마지막 좌석 번호의 소리로 고른다(A1, A3을)', async () => {
    const { user } = await openPageWith(
      fourSeats(),
      () => HttpResponse.json(detail({ seats: [aSeatRef({ id: 102, row: 'A', number: 2 }), aSeatRef({ id: 104, row: 'A', number: 4 })], amount: 60000 })),
    );
    gifts(noContent);
    const dialog = await openGiftConfirm(user, '바다', ['A1', 'A3']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByText('바다님에게 A1, A3을 선물했습니다.')).toBeInTheDocument();
  });

  it('R10: 나눠 선물 뒤 다시 불러오는 동안에는 카드·버튼 대신 "불러오는 중입니다."를 보여 주고 안내는 그 위에 둔다(지난 좌석을 보이지 않음)', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), async () => {
      await opened;
      return HttpResponse.json(remainingA1A2());
    });
    gifts(noContent);
    const dialog = await openGiftConfirm(user, '바다', ['A3', 'A4']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const loading = await page().findByText('불러오는 중입니다.');
    const notice = page().getByText('바다님에게 A3, A4를 선물했습니다.');
    expect(notice.compareDocumentPosition(loading) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    expect(page().queryByRole('button', { name: '선물하기' })).not.toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(notice).toHaveFocus();

    open();

    await page().findByText('A1, A2');
    expect(page().queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
    expect(page().getByText('바다님에게 A3, A4를 선물했습니다.')).toHaveFocus();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR, false],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE, false],
    ['404 NOT_FOUND', () => problem(404, 'NOT_FOUND'), MESSAGE.NOT_FOUND, true],
  ])(
    'R10: 나눠 선물 뒤 다시 불러오기가 %s면 상세를 불러오지 못한 때처럼 보이고 안내는 그 위에 둔다',
    async (_name, respond, message, link) => {
      const { user } = await openPageWith(fourSeats(), respond);
      gifts(noContent);
      const dialog = await openGiftConfirm(user, '바다', ['A3', 'A4']);

      await user.click(dialog.getByRole('button', { name: '선물하기' }));

      const error = await page().findByText(message);
      const notice = page().getByText('바다님에게 A3, A4를 선물했습니다.');
      expect(notice.compareDocumentPosition(error) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
      expect(page().queryByRole('article')).not.toBeInTheDocument();
      expect(page().queryByRole('link', { name: '내 예매' }) !== null).toBe(link);
    },
  );

  it('R10: 나눠 선물 안내는 다음 선물 요청을 보내면 지운다', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    const requests = gifts(noContent, async () => {
      await opened;
      return problem(500, 'INTERNAL_ERROR');
    });
    let dialog = await openGiftConfirm(user, '바다', ['A3', 'A4']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await page().findByText('A1, A2');
    expect(page().getByText('바다님에게 A3, A4를 선물했습니다.')).toBeInTheDocument();

    // 창을 열기만 해서는 지우지 않는다.
    await openGift(user);
    expect(page().getByText('바다님에게 A3, A4를 선물했습니다.')).toBeInTheDocument();
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: '닫기' }));

    dialog = await openGiftConfirm(user, '바다', ['A2']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    await waitFor(() => expect(requests).toHaveLength(2));
    expect(page().queryByText('바다님에게 A3, A4를 선물했습니다.')).not.toBeInTheDocument();
    open();
    expect(await within(screen.getByRole('dialog')).findByRole('alert')).toHaveTextContent(MESSAGE.INTERNAL_ERROR);
  });

  it('R10: 나눠 선물 안내는 취소 요청을 보내면 지운다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    gifts(noContent);
    cancels(() => problem(402, 'REFUND_FAILED'));
    const dialog = await openGiftConfirm(user, '바다', ['A3', 'A4']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await page().findByText('A1, A2');

    const confirm = await openConfirm(user);
    expect(page().getByText('바다님에게 A3, A4를 선물했습니다.')).toBeInTheDocument();
    await user.click(confirm.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.REFUND_FAILED);
    expect(page().queryByText('바다님에게 A3, A4를 선물했습니다.')).not.toBeInTheDocument();
  });

  it('R10: 나눠 선물 뒤 남은 예매를 다시 선물하는 창은 남은 좌석으로 고른다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    gifts(noContent);
    const dialog = await openGiftConfirm(user, '바다', ['A3', 'A4']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await page().findByText('A1, A2');

    await openGift(user);

    expect(seatGroup().getAllByRole('button').map((button) => button.textContent)).toEqual(['A1', 'A2']);
  });

  it('R10: 나눠 선물 요청 중에 화면을 떠나고 나중에 204가 오면 화면을 옮기거나 다시 불러오지 않는다(결정 0132)', async () => {
    const { open, opened } = gate();
    saveAccessToken('token-1');
    let loads = 0;
    server.use(
      http.get(RESERVATION_PATH, () => {
        loads += 1;
        return HttpResponse.json(fourSeats());
      }),
      worksHandler([]),
    );
    const { router, user } = renderApp(['/', PAGE_PATH]);
    await page().findByRole('heading', { level: 2, name: performance.title });
    const requests = gifts(async () => {
      await opened;
      return noContent();
    });
    const dialog = await openGiftConfirm(user, '바다', ['A3']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await waitFor(() => expect(requests).toHaveLength(1));

    await act(() => router.navigate(-1));
    expect(await page().findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();

    open();
    await act(() => settleRequests());

    expect(router.state.location.pathname).toBe('/');
    expect(loads).toBe(1);
  });
});

describe('예매 상세 화면: 선물 응답 "예매 내용이 바뀌었습니다"·"나눠 선물할 수 없음"', () => {
  it('R10: 선물 응답이 409 RESERVATION_CHANGED면 1단계로 돌아가 다시 불러오고, 고른 좌석은 비우고 닉네임은 두며, 다시 그린 좌석 버튼 아래(닉네임 칸 위)에 문구를 보여 주고 초점은 첫 좌석 버튼이다', async () => {
    const { user, loads } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    const requests = gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1', 'A2']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const message = await within(await screen.findByRole('dialog', { name: GIFT_TITLE })).findByText(RESERVATION_CHANGED);
    expect(message).toHaveAttribute('role', 'alert');
    expect(seatGroup().getAllByRole('button').map((button) => button.textContent)).toEqual(['A1', 'A2']);
    for (const button of seatGroup().getAllByRole('button')) expect(button).toHaveAttribute('aria-pressed', 'false');
    expect(nicknameInput()).toHaveValue('바다');
    expect(seatButton('A2').compareDocumentPosition(message) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(message.compareDocumentPosition(nicknameInput()) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    await waitFor(() => expect(seatButton('A1')).toHaveFocus());
    expect(loads.count).toBe(2);
    expect(requests).toHaveLength(1);
    // 뒤의 티켓 카드도 지금 예매다.
    expect(ticketText()).toContain('A1, A2');
    expect(ticketText()).toContain('60,000원');
  });

  it('R10: 거절 뒤 다시 불러오는 동안 창은 1단계에 머물러 좌석 자리에 "불러오는 중입니다."를 보이고 "다음"을 누를 수 없으며, 지난 좌석 버튼은 보이지 않는다', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), async () => {
      await opened;
      return HttpResponse.json(remainingA1A2());
    });
    gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1', 'A2']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const first = within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
    expect(first.getByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(first.queryByRole('group')).not.toBeInTheDocument();
    expect(nextButton()).toBeDisabled();
    expect(first.getByRole('button', { name: '닫기' })).toBeEnabled();
    expect(nicknameInput()).toHaveValue('바다');
    expect(nicknameInput()).toHaveFocus();
    // 칸에서 Enter를 눌러도 2단계로 가지 않는다.
    await user.keyboard('{Enter}');
    expect(screen.getByRole('dialog', { name: GIFT_TITLE })).toBeInTheDocument();

    open();

    expect(await first.findByText(RESERVATION_CHANGED)).toBeInTheDocument();
    expect(nextButton()).toBeEnabled();
    expect(first.queryByRole('status')).not.toBeInTheDocument();
    await waitFor(() => expect(seatButton('A1')).toHaveFocus());
  });

  it('R10: 다시 불러온 예매가 1석이면 좌석 자리 없이 "예매 내용이 바뀌었습니다" 문구를 닉네임 칸 위에 보여 주고 초점은 닉네임 칸이다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(oneSeat()));
    gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1', 'A2']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const first = within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
    const message = await first.findByText(RESERVATION_CHANGED);
    expect(first.queryByRole('group')).not.toBeInTheDocument();
    expect(message.compareDocumentPosition(nicknameInput()) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(nicknameInput()).toHaveFocus();
    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
  });

  it('R10: 선물 응답이 409 SPLIT_GIFT_NOT_ALLOWED면 다시 불러와 좌석 자리에 나눌 수 없다는 안내를 한 번만 보여 주고(결정 0680) 초점은 닉네임 칸이며, "다음"으로 모든 좌석을 보낸다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(fourSeats({ splittable: false })));
    const requests = gifts(() => problem(409, 'SPLIT_GIFT_NOT_ALLOWED'), noContent);
    server.use(reservationsHandler([]));
    const dialog = await openGiftConfirm(user, '바다', ['A3']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const first = within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
    await waitFor(() => expect(first.getAllByText(SPLIT_NOT_ALLOWED)).toHaveLength(1));
    expect(first.queryByRole('group')).not.toBeInTheDocument();
    // 보이는 문장은 한 번이지만, 그 거절로 다시 불러온 뒤에는 좌석 자리의 안내를 읽어 준다(리뷰 지적).
    expect(first.getByRole('alert')).toHaveTextContent(SPLIT_NOT_ALLOWED);
    expect(nicknameInput()).toHaveValue('바다');
    expect(nicknameInput()).toHaveFocus();

    await user.click(nextButton());
    const second = within(await screen.findByRole('dialog', { name: '바다님에게 선물할까요?' }));
    expect(second.getByText('보내는 좌석 A1, A2, A3, A4')).toBeInTheDocument();
    await user.click(second.getByRole('button', { name: '선물하기' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(seatIdsOf(requests)).toEqual([[103], [101, 102, 103, 104]]);
  });

  it('R10: SPLIT_GIFT_NOT_ALLOWED 뒤 다시 불러온 예매가 1석이면 좌석 자리 안내가 없으므로 그 문장을 닉네임 칸 위에 한 번 보여 준다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(oneSeat({ splittable: false })));
    gifts(() => problem(409, 'SPLIT_GIFT_NOT_ALLOWED'));
    const dialog = await openGiftConfirm(user, '바다', ['A3']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    const first = within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
    const message = await first.findByText(SPLIT_NOT_ALLOWED);
    expect(message).toHaveAttribute('role', 'alert');
    expect(first.getAllByText(SPLIT_NOT_ALLOWED)).toHaveLength(1);
    expect(message.compareDocumentPosition(nicknameInput()) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('R10: "예매 내용이 바뀌었습니다" 문구는 다시 고른 좌석으로 2단계에 가면 지우고, 그때 요청은 다시 고른 좌석을 보낸다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    const requests = gifts(() => problem(409, 'RESERVATION_CHANGED'), noContent);
    const dialog = await openGiftConfirm(user, '바다', ['A1', 'A2']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await within(await screen.findByRole('dialog', { name: GIFT_TITLE })).findByText(RESERVATION_CHANGED);

    await user.click(seatButton('A2'));
    await user.click(nextButton());
    const second = within(await screen.findByRole('dialog', { name: '바다님에게 선물할까요?' }));
    expect(second.getByText('보내는 좌석 A2')).toBeInTheDocument();
    expect(second.getByText('내게 남는 좌석 A1')).toBeInTheDocument();
    await user.click(second.getByRole('button', { name: '이전' }));

    expect(within(screen.getByRole('dialog', { name: GIFT_TITLE })).queryByText(RESERVATION_CHANGED)).not.toBeInTheDocument();
    await user.click(nextButton());
    await user.click(within(await screen.findByRole('dialog', { name: '바다님에게 선물할까요?' })).getByRole('button', { name: '선물하기' }));

    await waitFor(() => expect(requests).toHaveLength(2));
    expect(seatIdsOf(requests)).toEqual([[101, 102], [102]]);
  });

  it('R10: 거절 뒤 다시 불러오기가 404면 창을 닫고 상세의 404처럼(문구와 "내 예매" 링크, 카드 없음) 보인다', async () => {
    const { user } = await openPageWith(fourSeats(), () => problem(404, 'NOT_FOUND'));
    gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByText(MESSAGE.NOT_FOUND)).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(page().getByRole('link', { name: '내 예매' })).toHaveAttribute('href', '/reservations');
    expect(page().queryByRole('article')).not.toBeInTheDocument();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE],
  ])('R10: 거절 뒤 다시 불러오기가 %s면 창을 닫고 상세를 불러오지 못한 때처럼 문구만 보인다', async (_name, respond, message) => {
    const { user } = await openPageWith(fourSeats(), respond);
    gifts(() => problem(409, 'SPLIT_GIFT_NOT_ALLOWED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1']);

    await user.click(dialog.getByRole('button', { name: '선물하기' }));

    expect(await page().findByText(message)).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(page().queryByRole('link', { name: '내 예매' })).not.toBeInTheDocument();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
  });

  it('R10: 거절 뒤 다시 불러오는 동안 Esc로 창을 닫으면, 불러온 뒤 새로 그린 "선물하기"에 초점을 둔다', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), async () => {
      await opened;
      return HttpResponse.json(remainingA1A2());
    });
    gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    await within(await screen.findByRole('dialog', { name: GIFT_TITLE })).findByRole('status');

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    open();

    await page().findByText('A1, A2');
    await waitFor(() => expect(giftButton()).toHaveFocus());
  });

  it('R10: 거절 뒤 다시 불러오는 동안 닉네임을 고쳐 쓰면, 불러온 뒤에도 초점을 좌석 버튼으로 옮기지 않는다', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), async () => {
      await opened;
      return HttpResponse.json(remainingA1A2());
    });
    gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    const first = within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
    await first.findByRole('status');
    expect(nicknameInput()).toHaveFocus();

    await user.type(nicknameInput(), '하늘');
    open();

    expect(await first.findByText(RESERVATION_CHANGED)).toBeInTheDocument();
    expect(nicknameInput()).toHaveFocus();
    expect(nicknameInput()).toHaveValue('바다하늘');
    await user.keyboard(' ');
    expect(seatButton('A1')).toHaveAttribute('aria-pressed', 'false');
  });

  it('R10: 다시 불러오는 동안 "닫기"로 창을 닫으면 불러온 뒤 상세만 보이고, 다시 열면 빈 1단계다', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), async () => {
      await opened;
      return HttpResponse.json(remainingA1A2());
    });
    gifts(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openGiftConfirm(user, '바다', ['A1']);
    await user.click(dialog.getByRole('button', { name: '선물하기' }));
    const first = within(await screen.findByRole('dialog', { name: GIFT_TITLE }));
    await first.findByRole('status');

    await user.click(first.getByRole('button', { name: '닫기' }));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    open();

    await page().findByText('A1, A2');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await openGift(user);
    expect(nicknameInput()).toHaveValue('');
    expect(within(screen.getByRole('dialog')).queryByText(RESERVATION_CHANGED)).not.toBeInTheDocument();
  });
});

describe('예매 상세 화면: 취소 응답 "예매 내용이 바뀌었습니다"', () => {
  it('R9: 취소 응답이 409 RESERVATION_CHANGED면 창을 닫고 상세를 다시 불러와 지금 좌석·금액을 보여 주고, 버튼 아래에 문구를 보여 주며 초점은 그 문구다', async () => {
    const { user, loads } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    const requests = cancels(() => problem(409, 'RESERVATION_CHANGED'));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    await page().findByText('A1, A2');
    expect(ticketText()).toContain('60,000원');
    expectAlertLines([RESERVATION_CHANGED]);
    await waitFor(() => expect(page().getByRole('alert')).toHaveFocus());
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeEnabled();
    expect(loads.count).toBe(2);
    expect(seatIdsOf(requests)).toEqual([[101, 102, 103, 104]]);
  });

  it('R9: 다시 불러온 뒤 다시 취소하면 지금 좌석을 보내고, 확인 창은 지금 좌석과 금액을 보여 준다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2()));
    const requests = cancels(() => problem(409, 'RESERVATION_CHANGED'), () => problem(402, 'REFUND_FAILED'));
    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));
    await page().findByText('A1, A2');

    const confirm = await openConfirm(user);
    expect(confirm.getByText('좌석 A1, A2')).toBeInTheDocument();
    expect(confirm.getByText('환불 금액 60,000원')).toBeInTheDocument();
    await user.click(confirm.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByText(MESSAGE.REFUND_FAILED)).toBeInTheDocument();
    expect(seatIdsOf(requests)).toEqual([[101, 102, 103, 104], [101, 102]]);
  });

  it('R9: 취소 거절 뒤 다시 불러오는 동안에는 카드·버튼 대신 "불러오는 중입니다."를 보이고 문구는 그 위에 둔다', async () => {
    const { open, opened } = gate();
    const { user } = await openPageWith(fourSeats(), async () => {
      await opened;
      return HttpResponse.json(remainingA1A2());
    });
    cancels(() => problem(409, 'RESERVATION_CHANGED'));

    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));

    const loading = await page().findByText('불러오는 중입니다.');
    const alert = page().getByRole('alert');
    expect(alert).toHaveTextContent(RESERVATION_CHANGED);
    expect(alert.compareDocumentPosition(loading) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    await waitFor(() => expect(alert).toHaveFocus());

    open();

    await page().findByText('A1, A2');
    expect(page().getByRole('alert')).toHaveFocus();
  });

  it('R9: 다시 불러온 예매가 ON_SITE면 현장 취소 안내 아래에 문구를 더한다', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2({ cancellation: 'ON_SITE' })));
    cancels(() => problem(409, 'RESERVATION_CHANGED'));

    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));

    await page().findByText('A1, A2');
    expectAlertLines([MESSAGE.ON_SITE, RESERVATION_CHANGED]);
    expect(cancelButton()).toBeDisabled();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR, false],
    ['404 NOT_FOUND', () => problem(404, 'NOT_FOUND'), MESSAGE.NOT_FOUND, true],
  ])('R9: 취소 거절 뒤 다시 불러오기가 %s면 상세를 불러오지 못한 때처럼 보이고 문구는 그 위에 둔다', async (_name, respond, message, link) => {
    const { user } = await openPageWith(fourSeats(), respond);
    cancels(() => problem(409, 'RESERVATION_CHANGED'));

    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));

    const error = await page().findByText(message);
    const changed = page().getByText(RESERVATION_CHANGED);
    expect(changed.compareDocumentPosition(error) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    expect(page().queryByRole('link', { name: '내 예매' }) !== null).toBe(link);
  });

  it('R9: 취소 거절 뒤 다시 불러오는 중에 화면을 떠나면 늦게 온 상세 응답으로 아무것도 하지 않는다', async () => {
    const { open, opened } = gate();
    saveAccessToken('token-1');
    let loads = 0;
    server.use(
      http.get(RESERVATION_PATH, async () => {
        loads += 1;
        if (loads === 1) return HttpResponse.json(fourSeats());
        await opened;
        return HttpResponse.json(remainingA1A2());
      }),
      worksHandler([]),
    );
    cancels(() => problem(409, 'RESERVATION_CHANGED'));
    const { router, user } = renderApp(['/', PAGE_PATH]);
    await page().findByRole('heading', { level: 2, name: performance.title });
    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));
    await page().findByText('불러오는 중입니다.');

    await act(() => router.navigate(-1));
    expect(await page().findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    open();
    await act(() => settleRequests());

    expect(router.state.location.pathname).toBe('/');
    expect(loads).toBe(2);
  });
});

/** 티켓 카드의 입장 QR 코드 그림 */
function entryQr() {
  return within(page().getByRole('article')).getByRole('img', { name: '입장 QR 코드' });
}

const QR_GUIDE = '입장할 때 직원에게 이 QR 코드를 보여 주세요.';
const CHECKED_IN = '입장한 예매는 취소하거나 선물할 수 없습니다.';
/** 나누기·선물로 바뀐 새 입장 코드(spec 2.7) */
const NEW_ENTRY_CODE = 'CC1-0A1B2C3D4E5F60718293A4B5C6D7E8F9';

describe('예매 상세 화면: 입장 QR 코드(R14)', () => {
  it('R14: 티켓 카드에 이 예매의 입장 코드를 담은 QR 코드(이름 "입장 QR 코드")를 그리고, 입장 코드는 화면 어디에도 글자로 보이지 않는다', async () => {
    await openPage();

    expect(decodeQrSvg(entryQr())).toBe(ENTRY_CODE);
    expect(within(page().getByRole('article')).getByText(QR_GUIDE)).toBeInTheDocument();
    // 옆 사람이 받아 적지 못하게 값은 글자로도, 속성으로도 두지 않는다(spec 7.12).
    expect(document.body.textContent).not.toContain(ENTRY_CODE);
    expect(document.body.innerHTML).not.toContain(ENTRY_CODE);
  });

  it.each([
    ['현장 취소만 남은 예매(ON_SITE)', { cancellation: 'ON_SITE' as const }],
    ['시작한 공연(CLOSED, 늦게 온 관객)', { cancellation: 'CLOSED' as const }],
    ['선물받은 예매', { giftedBy: SENDER }],
  ])('R14: %s에도 QR 코드를 보여 준다', async (_, overrides) => {
    await openPage(PAGE_PATH, detail(overrides));

    expect(decodeQrSvg(entryQr())).toBe(ENTRY_CODE);
    expect(page().queryByText(/^입장 완료/)).not.toBeInTheDocument();
  });

  it('R14: 나눠 선물한 뒤 다시 불러온 상세의 새 입장 코드로 QR 코드를 다시 그린다(따로 알리지 않는다)', async () => {
    const { user } = await openPageWith(fourSeats(), () => HttpResponse.json(remainingA1A2({ entryCode: NEW_ENTRY_CODE })));
    gifts(noContent);
    expect(decodeQrSvg(entryQr())).toBe(ENTRY_CODE);

    const confirm = await openGiftConfirm(user, '봄날', ['A3', 'A4']);
    await user.click(confirm.getByRole('button', { name: '선물하기' }));

    await page().findByText('A1, A2');
    expect(decodeQrSvg(entryQr())).toBe(NEW_ENTRY_CODE);
    expect(page().queryByText(/QR 코드가 바뀌/)).not.toBeInTheDocument();
  });
});

describe('예매 상세 화면: 입장한 예매(R15)', () => {
  it('R15: 입장한 예매면 QR 코드와 그 안내 대신 같은 자리에 "입장 완료 · 일시"를 보인다', async () => {
    await openPage(PAGE_PATH, detail({ checkedInAt: '2026-12-20T09:32:00Z' }));

    const ticket = within(page().getByRole('article'));
    expect(ticket.getByText('입장 완료 · 2026. 12. 20.(일) 18:32')).toBeInTheDocument();
    expect(ticket.queryByRole('img', { name: '입장 QR 코드' })).not.toBeInTheDocument();
    expect(ticket.queryByText(QR_GUIDE)).not.toBeInTheDocument();
    // 금액 줄 뒤에 온다.
    const text = ticketText();
    expect(text.indexOf('입장 완료')).toBeGreaterThan(text.indexOf('금액 60,000원'));
  });

  it.each([
    ['취소·선물할 수 있는 예매(AVAILABLE)', {}],
    ['현장 취소만 남은 예매(ON_SITE)', { cancellation: 'ON_SITE' as const }],
    ['시작한 공연(CLOSED)', { cancellation: 'CLOSED' as const }],
    ['선물받은 예매', { giftedBy: SENDER }],
    ['현장 취소만 남은 선물받은 예매', { cancellation: 'ON_SITE' as const, giftedBy: SENDER }],
  ])('R9·R10·R15: 입장한 %s는 "예매 취소"·"선물하기"를 누를 수 없고 안내는 입장한 예매 하나다', async (_, overrides) => {
    await openPage(PAGE_PATH, detail({ checkedInAt: '2026-12-20T09:32:00Z', ...overrides }));

    expect(cancelButton()).toBeDisabled();
    expect(giftButton()).toBeDisabled();
    expect(seatViewButton()).toBeEnabled();
    expectAlertLines([CHECKED_IN]);
    // 화면 맨 아래 안내 목록은 그대로다.
    for (const line of GUIDE) expect(page().getByText(line)).toBeInTheDocument();
  });

  it('R15: 입장 전 예매에는 입장 완료와 입장한 예매 안내가 없다', async () => {
    await openPage();

    expect(page().queryByText(/^입장 완료/)).not.toBeInTheDocument();
    expect(page().queryByText(CHECKED_IN)).not.toBeInTheDocument();
    expect(cancelButton()).toBeEnabled();
    expect(giftButton()).toBeEnabled();
  });
});

describe('예매 상세 화면: 취소·선물 응답 "입장한 예매"(R15)', () => {
  const checkedIn = () => HttpResponse.json(detail({ checkedInAt: '2026-12-20T09:32:00Z' }));

  it('R9·R15: 취소 응답이 409 RESERVATION_CHECKED_IN이면 창을 닫고 다시 불러와 입장한 예매로 보이며, 안내는 한 줄이고 초점은 그 안내다', async () => {
    const { user, loads } = await openPageWith(detail(), checkedIn);
    cancels(() => problem(409, 'RESERVATION_CHECKED_IN'));

    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));

    expect(await page().findByText('입장 완료 · 2026. 12. 20.(일) 18:32')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeDisabled();
    expect(giftButton()).toBeDisabled();
    expectAlertLines([CHECKED_IN]);
    await waitFor(() => expect(page().getByRole('alert')).toHaveFocus());
    expect(loads.count).toBe(2);
  });

  it('R10·R15: 선물 응답이 409 RESERVATION_CHECKED_IN이면 창을 닫고 다시 불러와 입장한 예매로 보이며, 초점은 안내다', async () => {
    const { user, loads } = await openPageWith(detail(), checkedIn);
    gifts(() => problem(409, 'RESERVATION_CHECKED_IN'));

    const confirm = await openGiftConfirm(user);
    await user.click(confirm.getByRole('button', { name: '선물하기' }));

    expect(await page().findByText('입장 완료 · 2026. 12. 20.(일) 18:32')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeDisabled();
    expect(giftButton()).toBeDisabled();
    expectAlertLines([CHECKED_IN]);
    await waitFor(() => expect(page().getByRole('alert')).toHaveFocus());
    expect(loads.count).toBe(2);
  });

  it.each([
    ['409 RESERVATION_CHANGED', () => problem(409, 'RESERVATION_CHANGED')],
    ['409 SPLIT_GIFT_NOT_ALLOWED', () => problem(409, 'SPLIT_GIFT_NOT_ALLOWED')],
  ])('R10·R15: 선물 응답이 %s라 다시 불러온 예매가 입장한 예매면 선물 창을 닫고, 입장한 예매 안내 하나와 막힌 두 버튼을 보인다(초점은 안내)', async (_, respond) => {
    const { user, loads } = await openPageWith(fourSeats(), () => HttpResponse.json(fourSeats({ checkedInAt: '2026-12-20T09:32:00Z' })));
    const requests = gifts(respond);

    const confirm = await openGiftConfirm(user, '바다', ['A3', 'A4']);
    await user.click(confirm.getByRole('button', { name: '선물하기' }));

    expect(await page().findByText('입장 완료 · 2026. 12. 20.(일) 18:32')).toBeInTheDocument();
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(cancelButton()).toBeDisabled();
    expect(giftButton()).toBeDisabled();
    expectAlertLines([CHECKED_IN]);
    await waitFor(() => expect(page().getByRole('alert')).toHaveFocus());
    expect(loads.count).toBe(2);
    expect(requests).toHaveLength(1);
  });

  it.each([
    ['취소', 'cancel'],
    ['선물', 'gift'],
  ])('R15: %s 거절 뒤 다시 불러오는 동안은 카드·버튼 대신 "불러오는 중입니다."를 보이고 문구는 그 위에 둔다', async (_, kind) => {
    const { open, opened } = gate();
    const { user } = await openPageWith(detail(), async () => {
      await opened;
      return checkedIn();
    });
    if (kind === 'cancel') {
      cancels(() => problem(409, 'RESERVATION_CHECKED_IN'));
      await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));
    } else {
      gifts(() => problem(409, 'RESERVATION_CHECKED_IN'));
      await user.click((await openGiftConfirm(user)).getByRole('button', { name: '선물하기' }));
    }

    const loading = await page().findByText('불러오는 중입니다.');
    const alert = page().getByRole('alert');
    expect(alert).toHaveTextContent(CHECKED_IN);
    expect(alert.compareDocumentPosition(loading) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(page().queryByRole('article')).not.toBeInTheDocument();

    open();

    expect(await page().findByText('입장 완료 · 2026. 12. 20.(일) 18:32')).toBeInTheDocument();
    expectAlertLines([CHECKED_IN]);
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), MESSAGE.INTERNAL_ERROR, false],
    ['404 NOT_FOUND', () => problem(404, 'NOT_FOUND'), MESSAGE.NOT_FOUND, true],
    ['응답 없음', () => HttpResponse.error(), MESSAGE.NO_RESPONSE, false],
  ])('R15: 거절 뒤 다시 불러오기가 %s면 상세를 불러오지 못한 때처럼 보이고 문구는 그 위에 둔다', async (_name, respond, message, link) => {
    const { user } = await openPageWith(detail(), respond);
    cancels(() => problem(409, 'RESERVATION_CHECKED_IN'));

    await user.click((await openConfirm(user)).getByRole('button', { name: '예매 취소' }));

    const error = await page().findByText(message);
    const notice = page().getByText(CHECKED_IN);
    expect(notice.compareDocumentPosition(error) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(page().queryByRole('article')).not.toBeInTheDocument();
    expect(page().queryByRole('link', { name: '내 예매' }) !== null).toBe(link);
  });
});
