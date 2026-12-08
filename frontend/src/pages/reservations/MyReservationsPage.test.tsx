import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { MyReservation } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aPerformance, aMyReservation, aReservationDetail, aSeatRef } from '../../test/data';
import {
  cancelHandler,
  giftHandler,
  problem,
  reservationDetailHandler,
  RESERVATIONS_PATH,
  reservationsHandler,
  worksHandler,
} from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

/** 화면 본문(main). 공통 헤더의 메뉴와 섞이지 않게 여기서 찾는다. */
function page() {
  return within(screen.getByRole('main'));
}

async function login(user: ReturnType<typeof renderApp>['user'], token = 'token-1') {
  server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: token, expiresIn: 3600 })));
  // 라우터는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 이전 화면이 남아 있을 수 있다.
  await user.type(await screen.findByLabelText('아이디'), 'user1');
  await user.type(screen.getByLabelText('비밀번호'), 'password1');
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

describe('내 예매 화면', () => {
  it('R6: 로그인하지 않고 내 예매 화면에 들어가면 로그인 화면으로 보내고, 로그인하면 내 예매 화면으로 돌아온다', async () => {
    server.use(reservationsHandler([aMyReservation({ performance: aPerformance({ title: '작은 방의 햄릿' }) })]));
    const { router, user } = renderApp('/reservations');

    expect(router.state.location.pathname).toBe('/login');
    expect(screen.queryByRole('heading', { name: '내 예매' })).not.toBeInTheDocument();

    await login(user);

    expect(await screen.findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(await screen.findByRole('heading', { name: '작은 방의 햄릿' })).toBeInTheDocument();
  });

  it('예매마다 공연 제목, 일시(한국 시간)·장소, 좌석, 금액을 API가 준 순서(최신순)대로 보여 준다', async () => {
    saveAccessToken('token-1');
    server.use(
      reservationsHandler([
        aMyReservation({
          id: 9,
          performance: aPerformance({ title: '한여름 밤의 꿈', venue: '혜화 소극장', startsAt: '2027-01-15T15:30:00Z' }),
          seats: [aSeatRef({ id: 201, row: 'B', number: 3 })],
          amount: 45000,
          reservedAt: '2026-12-02T00:00:00Z',
        }),
        aMyReservation({
          id: 4,
          performance: aPerformance({ title: '작은 방의 햄릿', venue: '대학로 커튼홀', startsAt: '2026-12-20T10:00:00Z' }),
          seats: [aSeatRef({ id: 101, row: 'A', number: 1 }), aSeatRef({ id: 102, row: 'A', number: 2 })],
          amount: 60000,
          reservedAt: '2026-12-01T00:00:00Z',
        }),
      ]),
    );

    renderApp('/reservations');

    const items = await page().findAllByRole('listitem');
    expect(items).toHaveLength(2);
    expect(within(items[0]).getByRole('heading', { name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(items[0]).toHaveTextContent('2027. 1. 16.(토) 00:30 · 혜화 소극장');
    expect(items[0]).toHaveTextContent('좌석 B3');
    expect(items[0]).toHaveTextContent('금액 45,000원');
    expect(within(items[1]).getByRole('heading', { name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(items[1]).toHaveTextContent('2026. 12. 20.(일) 19:00 · 대학로 커튼홀');
    expect(items[1]).toHaveTextContent('좌석 A1, A2');
    expect(items[1]).toHaveTextContent('금액 60,000원');
  });

  it('예매 카드 전체가 그 예매의 예매 상세(/reservations/{id}) 링크이고, 링크 이름은 카드의 글자(제목, 일시·장소, 좌석, 금액)다', async () => {
    saveAccessToken('token-1');
    const reservation = aMyReservation({
      id: 4,
      performance: aPerformance({ title: '작은 방의 햄릿', venue: '대학로 커튼홀', startsAt: '2026-12-20T10:00:00Z' }),
      seats: [aSeatRef({ id: 101, row: 'A', number: 1 }), aSeatRef({ id: 102, row: 'A', number: 2 })],
      amount: 60000,
    });
    server.use(
      reservationsHandler([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) }), reservation]),
      reservationDetailHandler(aReservationDetail({ ...reservation })),
    );
    const { router, user } = renderApp('/reservations');

    const items = await page().findAllByRole('listitem');
    const link = within(items[1]).getByRole('link');
    expect(link).toHaveAccessibleName('작은 방의 햄릿 2026. 12. 20.(일) 19:00 · 대학로 커튼홀 좌석 A1, A2 금액 60,000원');
    expect(link).toHaveAttribute('href', '/reservations/4');
    expect(within(items[0]).getByRole('link')).toHaveAttribute('href', '/reservations/9');
    // 카드의 글자와 포스터가 모두 링크 안에 있다(카드 전체가 링크).
    expect(link).toHaveTextContent(items[1].textContent ?? '');
    expect(link).toContainElement(posterIn(items[1]));

    await user.click(link);

    expect(await page().findByRole('heading', { level: 1, name: '예매 상세' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations/4');
  });

  it('R10: 선물받은 예매 카드는 공연 제목 위에 "{보낸 사람 닉네임}님이 보낸 선물"을 보여 주고 링크 이름도 그것으로 시작하며, 선물받지 않은 예매 카드에는 없다', async () => {
    saveAccessToken('token-1');
    server.use(
      reservationsHandler([
        aMyReservation({
          id: 9,
          performance: aPerformance({ title: '한여름 밤의 꿈', venue: '혜화 소극장', startsAt: '2027-01-15T15:30:00Z' }),
          seats: [aSeatRef({ id: 201, row: 'B', number: 3 })],
          amount: 45000,
          giftedBy: '커튼콜관객',
        }),
        aMyReservation({ id: 4, performance: aPerformance({ title: '작은 방의 햄릿' }), giftedBy: null }),
      ]),
    );

    renderApp('/reservations');

    const items = await page().findAllByRole('listitem');
    const giftLink = within(items[0]).getByRole('link');
    expect(giftLink).toHaveAccessibleName('커튼콜관객님이 보낸 선물 한여름 밤의 꿈 2027. 1. 16.(토) 00:30 · 혜화 소극장 좌석 B3 금액 45,000원');
    // 꼬리표는 공연 제목 앞(위)에 있다.
    const tag = within(items[0]).getByText('커튼콜관객님이 보낸 선물');
    const title = within(items[0]).getByRole('heading', { name: '한여름 밤의 꿈' });
    expect(tag.compareDocumentPosition(title) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(within(items[1]).queryByText(/님이 보낸 선물/)).not.toBeInTheDocument();
    expect(within(items[1]).getByRole('link')).toHaveAccessibleName(/^작은 방의 햄릿 /);
  });

  it('예매마다 공연 정보 옆에 posterUrl의 포스터를 대체 글 없이(꾸밈 그림) 보여 주고, posterUrl이 null이면 기본 이미지를 보여 준다', async () => {
    saveAccessToken('token-1');
    server.use(
      reservationsHandler([
        aMyReservation({ id: 9, performance: aPerformance({ title: '다락방의 갈매기', posterUrl: '/posters/attic-seagull.svg' }) }),
        aMyReservation({ id: 4, performance: aPerformance({ title: '이름 없는 공연', posterUrl: null }) }),
      ]),
    );

    renderApp('/reservations');

    const items = await page().findAllByRole('listitem');
    expect(items).toHaveLength(2);
    expectDecorativePoster(items[0], '/posters/attic-seagull.svg');
    expectDecorativePoster(items[1], DEFAULT_POSTER_URL);
  });

  it('포스터를 불러오지 못하면 기본 이미지로 바꾼다', async () => {
    saveAccessToken('token-1');
    server.use(reservationsHandler([aMyReservation({ performance: aPerformance({ posterUrl: '/posters/no-such-file.svg' }) })]));
    renderApp('/reservations');
    const [item] = await page().findAllByRole('listitem');

    fireEvent.error(posterIn(item));

    expectDecorativePoster(item, DEFAULT_POSTER_URL);
  });

  it('응답을 받기 전에는 "불러오는 중입니다."를 보여 주고, 받으면 지운다', async () => {
    saveAccessToken('token-1');
    let release!: () => void;
    const released = new Promise<void>((resolve) => (release = resolve));
    server.use(
      http.get(RESERVATIONS_PATH, async () => {
        await released;
        return HttpResponse.json([aMyReservation({ performance: aPerformance({ title: '작은 방의 햄릿' }) })]);
      }),
    );
    renderApp('/reservations');

    expect(await screen.findByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(page().queryByRole('listitem')).not.toBeInTheDocument();

    release();

    expect(await screen.findByRole('heading', { name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(screen.queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
  });

  it('예매가 없으면 "예매 내역이 없습니다."와 공연 목록 링크를 보여 주고, 링크를 누르면 공연 목록으로 간다', async () => {
    saveAccessToken('token-1');
    server.use(reservationsHandler([]), worksHandler([]));
    const { router, user } = renderApp('/reservations');

    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예매 내역이 없습니다.'));
    expect(page().queryByRole('list')).not.toBeInTheDocument();
    const link = page().getByRole('link', { name: '공연 목록' });
    expect(link).toHaveAttribute('href', '/');

    await user.click(link);

    expect(router.state.location.pathname).toBe('/');
    expect(await screen.findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['응답 없음(네트워크 오류)', () => HttpResponse.error(), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
  ])('%s면 code별 안내 문구를 role="alert"로 보여 주고 목록·빈 목록 문구는 보여 주지 않는다', async (_name, respond, message) => {
    saveAccessToken('token-1');
    server.use(http.get(RESERVATIONS_PATH, respond));

    renderApp('/reservations');

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
    expect(page().queryByRole('list')).not.toBeInTheDocument();
    expect(page().queryByRole('link', { name: '공연 목록' })).not.toBeInTheDocument();
  });

  it('R6: 내 예매 요청이 401 AUTH_REQUIRED면 화면이 따로 처리하지 않아도 공통 처리로 로그인 화면에 가고, 로그인하면 내 예매로 돌아온다', async () => {
    saveAccessToken('expired-token');
    server.use(
      http.get(RESERVATIONS_PATH, ({ request }) =>
        request.headers.get('Authorization') === 'Bearer new-token'
          ? HttpResponse.json([aMyReservation({ performance: aPerformance({ title: '작은 방의 햄릿' }) })])
          : problem(401, 'AUTH_REQUIRED'),
      ),
    );
    const { router, user } = renderApp('/reservations');

    // 내 예매 화면도 받은 오류의 문구를 잠시 보여 줄 수 있으므로, 로그인 화면이 그려진 뒤에 문구를 확인한다.
    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByRole('alert')).toHaveTextContent('로그인이 필요합니다.');
    expect(getAccessToken()).toBeNull();

    await login(user, 'new-token');

    expect(await screen.findByRole('heading', { name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });
});

describe('내 예매 화면: AUTH_REQUIRED 문구', () => {
  it('R6: 내 예매 요청이 AUTH_REQUIRED로 끝나도 내 예매 화면에는 "로그인이 필요합니다."를 그리지 않는다(다시 로그인한 뒤에 끝난 이전 요청)', async () => {
    saveAccessToken('expired-token');
    server.use(
      http.get(RESERVATIONS_PATH, () => {
        // 응답이 오기 전에 다른 곳에서 다시 로그인한 상황. 이전 토큰의 AUTH_REQUIRED라 공통 처리는 화면을 옮기지 않는다(결정 0043).
        saveAccessToken('new-token');
        return problem(401, 'AUTH_REQUIRED');
      }),
    );
    const { router } = renderApp('/reservations');

    await waitFor(() => expect(screen.queryByRole('status')).not.toBeInTheDocument());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });
});

describe('내 예매 화면: 취소 안내', () => {
  /** 예매 상세(예매 5, 금액 amount, 보낸 사람 giftedBy)에서 예매를 취소해 내 예매로 온다. 내 예매는 remaining을 준다. */
  async function cancelFromDetail(
    remaining: MyReservation[],
    amount = 60000,
    options: Parameters<typeof renderApp>[1] = {},
    giftedBy: string | null = null,
  ) {
    saveAccessToken('token-1');
    server.use(
      reservationDetailHandler(aReservationDetail({ id: 5, amount, giftedBy, performance: aPerformance({ title: '작은 방의 햄릿' }) })),
      cancelHandler(),
      reservationsHandler(remaining),
    );
    const rendered = renderApp(['/', '/reservations/5'], options);
    await rendered.user.click(await page().findByRole('button', { name: '예매 취소' }));
    const dialog = within(await screen.findByRole('dialog', { name: '예매를 취소할까요?' }));
    await rendered.user.click(dialog.getByRole('button', { name: '예매 취소' }));
    await page().findByRole('heading', { level: 1, name: '내 예매' });
    return rendered;
  }

  it('R9: 예매 상세에서 취소하고 오면 제목 아래에 취소한 예매의 금액으로 "예매를 취소했습니다. 90,000원이 환불됩니다."를 role="status"로 보여 주고 목록을 다시 불러온다', async () => {
    await cancelFromDetail([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })], 90000);

    const items = await page().findAllByRole('listitem');
    expect(page().getByRole('status')).toHaveTextContent('예매를 취소했습니다. 90,000원이 환불됩니다.');
    expect(items).toHaveLength(1);
    expect(within(items[0]).getByRole('heading', { name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(page().queryByRole('heading', { name: '작은 방의 햄릿' })).not.toBeInTheDocument();
    // 안내는 화면 제목 바로 아래(목록 위)에 있다.
    const notice = page().getByRole('status');
    expect(notice.compareDocumentPosition(page().getByRole('list')) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('R9: 취소하고 남은 예매가 없으면 취소 안내와 "예매 내역이 없습니다."를 함께 보여 준다', async () => {
    await cancelFromDetail([]);

    // '불러오는 중입니다.'도 status라 개수만 기다리면 불러오는 중에도 참이다. 목록을 받은 뒤의 문구를 기다린 뒤 센다(#192).
    await page().findByText('예매 내역이 없습니다.');
    expect(page().getAllByRole('status')).toHaveLength(2);
    const [notice, empty] = page().getAllByRole('status');
    expect(notice).toHaveTextContent('예매를 취소했습니다. 60,000원이 환불됩니다.');
    expect(empty).toHaveTextContent('예매 내역이 없습니다.');
    expect(page().getByRole('link', { name: '공연 목록' })).toBeInTheDocument();
  });

  it('R9: 다른 화면에 갔다가 다시 오면(메뉴로, 뒤로가기로) 취소 안내를 보여 주지 않는다', async () => {
    const remaining = [aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })];
    const { router, user } = await cancelFromDetail(remaining);
    await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' });
    expect(page().getByRole('status')).toHaveTextContent('예매를 취소했습니다.');
    server.use(worksHandler([]));

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '커튼콜' }));
    expect(await page().findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    await act(() => router.navigate(-1));

    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(page().queryByText(/예매를 취소했습니다/)).not.toBeInTheDocument();

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '커튼콜' }));
    await page().findByRole('heading', { level: 1, name: '공연 목록' });
    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '내 예매' }));

    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(page().queryByText(/예매를 취소했습니다/)).not.toBeInTheDocument();
  });

  it('R9: StrictMode로 그려도 취소 안내를 보여 준다', async () => {
    await cancelFromDetail([], 60000, { strict: true });

    expect(await page().findByText('예매를 취소했습니다. 60,000원이 환불됩니다.')).toBeInTheDocument();
  });

  it('R10: 선물받은 예매를 취소하고 오면 "예매를 취소했습니다. 결제한 {보낸 사람 닉네임}님에게 90,000원이 환불됩니다."를 보여 준다', async () => {
    await cancelFromDetail([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })], 90000, {}, '커튼콜관객');

    await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' });
    expect(page().getByRole('status')).toHaveTextContent('예매를 취소했습니다. 결제한 커튼콜관객님에게 90,000원이 환불됩니다.');
  });

  it('R10: 선물받은 예매의 취소 안내도 다른 화면에 갔다가 뒤로가기로 오면 보이지 않는다', async () => {
    const { router, user } = await cancelFromDetail([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })], 60000, {}, '커튼콜관객');
    await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' });
    expect(page().getByRole('status')).toHaveTextContent('결제한 커튼콜관객님에게');
    server.use(worksHandler([]));

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '커튼콜' }));
    await page().findByRole('heading', { level: 1, name: '공연 목록' });
    await act(() => router.navigate(-1));

    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(page().queryByText(/예매를 취소했습니다/)).not.toBeInTheDocument();
  });
});

describe('내 예매 화면: 선물 안내', () => {
  /** 예매 상세(예매 5)에서 받는 분 nickname으로 선물해 내 예매로 온다. 내 예매는 remaining을 준다. */
  async function giftFromDetail(remaining: MyReservation[], nickname = '봄날', options: Parameters<typeof renderApp>[1] = {}) {
    saveAccessToken('token-1');
    server.use(
      reservationDetailHandler(aReservationDetail({ id: 5, amount: 60000, performance: aPerformance({ title: '작은 방의 햄릿' }) })),
      giftHandler(),
      reservationsHandler(remaining),
    );
    const rendered = renderApp(['/', '/reservations/5'], options);
    const { user } = rendered;
    await user.click(await page().findByRole('button', { name: '선물하기' }));
    const first = within(await screen.findByRole('dialog', { name: '예매 선물하기' }));
    await user.type(first.getByRole('textbox', { name: '받는 분 닉네임' }), nickname);
    await user.click(first.getByRole('button', { name: '다음' }));
    const second = within(await screen.findByRole('dialog', { name: `${nickname.normalize('NFC')}님에게 선물할까요?` }));
    await user.click(second.getByRole('button', { name: '선물하기' }));
    await page().findByRole('heading', { level: 1, name: '내 예매' });
    return rendered;
  }

  it('R10: 예매 상세에서 선물하고 오면 제목 아래에 "{닉네임}님에게 예매를 선물했습니다."를 role="status"로 보여 주고 목록을 다시 불러온다', async () => {
    await giftFromDetail([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })]);

    const items = await page().findAllByRole('listitem');
    expect(page().getByRole('status')).toHaveTextContent('봄날님에게 예매를 선물했습니다.');
    expect(items).toHaveLength(1);
    expect(page().queryByRole('heading', { name: '작은 방의 햄릿' })).not.toBeInTheDocument();
    const notice = page().getByRole('status');
    expect(notice.compareDocumentPosition(page().getByRole('list')) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('R10: 안내의 닉네임은 선물 창에 입력한 값을 NFC로 바꾼 것이다', async () => {
    // 'Bob밥'을 풀어 쓴(NFD) 입력
    await giftFromDetail([], 'Bob\u1107\u1161\u11B8');

    expect(await page().findByText('Bob밥님에게 예매를 선물했습니다.')).toBeInTheDocument();
  });

  it('R10: 선물하고 남은 예매가 없으면 선물 안내와 "예매 내역이 없습니다."를 함께 보여 준다', async () => {
    await giftFromDetail([]);

    // '불러오는 중입니다.'도 status라 개수만 기다리면 불러오는 중에도 참이다. 목록을 받은 뒤의 문구를 기다린 뒤 센다(#192).
    await page().findByText('예매 내역이 없습니다.');
    expect(page().getAllByRole('status')).toHaveLength(2);
    const [notice, empty] = page().getAllByRole('status');
    expect(notice).toHaveTextContent('봄날님에게 예매를 선물했습니다.');
    expect(empty).toHaveTextContent('예매 내역이 없습니다.');
  });

  it('R10: 다른 화면에 갔다가 다시 오면(메뉴로, 뒤로가기로) 선물 안내를 보여 주지 않는다', async () => {
    const { router, user } = await giftFromDetail([aMyReservation({ id: 9, performance: aPerformance({ title: '한여름 밤의 꿈' }) })]);
    await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' });
    expect(page().getByRole('status')).toHaveTextContent('봄날님에게 예매를 선물했습니다.');
    server.use(worksHandler([]));

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '커튼콜' }));
    expect(await page().findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    await act(() => router.navigate(-1));

    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(page().queryByText(/선물했습니다/)).not.toBeInTheDocument();

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '커튼콜' }));
    await page().findByRole('heading', { level: 1, name: '공연 목록' });
    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '내 예매' }));

    expect(await page().findByRole('heading', { level: 2, name: '한여름 밤의 꿈' })).toBeInTheDocument();
    expect(page().queryByText(/선물했습니다/)).not.toBeInTheDocument();
  });

  it('R10: StrictMode로 그려도 선물 안내를 보여 준다', async () => {
    await giftFromDetail([], '봄날', { strict: true });

    expect(await page().findByText('봄날님에게 예매를 선물했습니다.')).toBeInTheDocument();
  });
});

describe('내 예매 화면: 입장한 예매(R15)', () => {
  it('R15: 입장한 예매(checkedInAt이 있음)도 다른 예매와 같은 카드로 보이고 입장 완료는 보이지 않는다', async () => {
    saveAccessToken('token-1');
    server.use(
      reservationsHandler([
        aMyReservation({ id: 2, checkedInAt: '2026-12-20T09:32:00Z', seats: [aSeatRef({ id: 101, row: 'A', number: 1 })], amount: 30000 }),
      ]),
    );
    renderApp('/reservations');

    const link = within((await page().findAllByRole('listitem'))[0]).getByRole('link');

    expect(link).toHaveAccessibleName('작은 방의 햄릿 2026. 12. 20.(일) 19:00 · 대학로 커튼홀 좌석 A1 금액 30,000원');
    expect(page().queryByText(/입장/)).not.toBeInTheDocument();
  });
});
