import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import type { ReservationDetail } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aPerformance, aReservation, aReservationDetail, aSeatPlace, aSeatRef } from '../../test/data';
import {
  cancelHandler,
  problem,
  RESERVATION_PATH,
  reservationDetailHandler,
  reservationsHandler,
  worksHandler,
  type CancelRequestRecord,
} from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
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

const GUIDE = [
  '공연 시작 20분 전까지 이 화면에서 예매를 취소할 수 있습니다.',
  '공연 시작 20분 전부터 공연 시작 전까지는 현장에서 취소할 수 있습니다.',
  '취소하면 결제 금액 전액이 환불됩니다.',
];
const MESSAGE = {
  ON_SITE: '공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다.',
  CLOSED: '시작한 공연은 취소할 수 없습니다.',
  PERFORMANCE_STARTED: '이미 시작된 공연이라 예매할 수 없습니다.',
  NOT_FOUND: '요청한 정보를 찾을 수 없습니다.',
  REFUND_FAILED: '환불이 처리되지 않아 예매를 취소하지 못했습니다. 다시 시도해 주세요.',
  INVALID_INPUT: '입력한 내용을 확인해 주세요.',
  INTERNAL_ERROR: '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.',
  NO_RESPONSE: '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.',
};
const CONFIRM_TITLE = '예매를 취소할까요?';
const GIFT_NOTICE = '선물하기는 준비 중입니다.';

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

async function login(user: ReturnType<typeof renderApp>['user'], token = 'token-1') {
  server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: token, expiresIn: 3600 })));
  // 라우터는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 이전 화면이 남아 있을 수 있다.
  await user.type(await screen.findByLabelText('아이디'), 'user1');
  await user.type(screen.getByLabelText('비밀번호'), 'password1');
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

describe('예매 상세 화면: 표시', () => {
  it('화면 제목 "예매 상세" 아래 티켓 카드에 예매번호, 공연 제목, 일시(한국 시간), 장소·매수·좌석·금액을 보여 주고, QR 코드는 없다', async () => {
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
    ]) {
      const at = text.indexOf(line, from);
      expect(at, `${line}이(가) 앞 항목 뒤에 있다`).toBeGreaterThanOrEqual(0);
      from = at + line.length;
    }
    expect(page().queryByRole('img')).not.toBeInTheDocument();
    expect(page().queryByText(/QR/)).not.toBeInTheDocument();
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

  it('카드 밑에 버튼 "예매 취소"·"좌석 보기"·"선물하기"를 두고, 그 아래에 안내 문구 세 줄을 늘 보여 준다', async () => {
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

  it('R7: cancellation이 CLOSED면 "예매 취소"는 남기되 누를 수 없고 "시작한 공연은 취소할 수 없습니다."를 보여 주며, "좌석 보기"는 열 수 있다', async () => {
    // 기기 시계로는 시작 전이어도 서버가 CLOSED라고 했으면 그대로 따른다.
    vi.useFakeTimers({ toFake: ['Date'] });
    vi.setSystemTime(new Date('2026-12-01T00:00:00Z'));
    const { user } = await openPage(PAGE_PATH, detail({ cancellation: 'CLOSED' }));

    expect(cancelButton()).toBeDisabled();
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

  it('R9: 창의 "예매 취소"가 본문 없는 취소 요청을 보내고, 204면 창을 닫고 내 예매로 지금 기록을 바꿔(replace) 옮긴다', async () => {
    const { router, user } = await openPage(['/', PAGE_PATH]);
    const requests = cancels(noContent);
    server.use(reservationsHandler([aReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })]), worksHandler([]));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(requests).toEqual([{ reservationId: '5', authorization: 'Bearer token-1', body: '' }]);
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
  it('R7: 취소 응답이 409 PERFORMANCE_STARTED면 확인 창을 닫고 CLOSED와 같이 보여 주며 "이미 시작된 공연이라 예매할 수 없습니다."는 보여 주지 않는다', async () => {
    const { user } = await openPage();
    const requests = cancels(() => problem(409, 'PERFORMANCE_STARTED'));
    const dialog = await openConfirm(user);

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('alert')).toHaveTextContent(MESSAGE.CLOSED);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(cancelButton()).toBeDisabled();
    expect(screen.queryByText(MESSAGE.PERFORMANCE_STARTED)).not.toBeInTheDocument();
    expect(seatViewButton()).toBeEnabled();
    // 누를 수 없게 된 '예매 취소' 대신 안내 문구로 초점을 옮긴다.
    expect(page().getByRole('alert')).toHaveFocus();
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
    expect(page().getByRole('alert')).toHaveFocus();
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
    expect(cancelButton()).toHaveFocus();

    dialog = await openConfirm(user);

    expect(page().queryByRole('alert')).not.toBeInTheDocument();

    await user.click(dialog.getByRole('button', { name: '예매 취소' }));

    expect(await page().findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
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
      expect(cancelButton()).toHaveFocus();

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

describe('예매 상세 화면: 선물하기', () => {
  it('"선물하기"를 누르면 "선물하기는 준비 중입니다."를 role="status"로 보여 주고 요청을 보내지 않는다', async () => {
    const { user } = await openPage();

    await user.click(giftButton());

    expect(page().getByRole('status')).toHaveTextContent(GIFT_NOTICE);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});
