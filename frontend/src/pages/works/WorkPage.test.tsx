import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { WorkSummary } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aPerformanceDetail, aWork, aWorkPerformance } from '../../test/data';
import { performanceDetailHandler, problem, queueHandlers, WORKS_PATH, worksHandler } from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

// 시간 버튼으로 가는 좌석 선택 화면은 줄을 선다(spec 7.2). 대기열은 바로 입장으로 둔다.
beforeEach(() => {
  server.use(...queueHandlers());
});

/**
 * 회차가 다섯인 작품. 한국 시간으로 11. 30.(월) 19:30, 12. 1.(화) 14:00·19:30, 12. 3.(목) 00:30·19:30이다.
 * 12. 3.의 두 회차는 UTC로는 12월 2일과 3일이라, UTC가 아니라 한국 날짜로 하루로 묶는지 본다. 모든 회차가 대학로 커튼홀·30,000원이다.
 * 남은 좌석은 회차마다 다르다(#127): 76/100석, 매진(0/100석), 100/100석, 3/64석, 76/100석.
 */
const HAMLET: WorkSummary = aWork({
  id: 1,
  title: '작은 방의 햄릿',
  posterUrl: '/posters/small-room-hamlet.svg',
  performances: [
    aWorkPerformance({ id: 10, startsAt: '2026-11-30T10:30:00Z' }),
    aWorkPerformance({ id: 11, startsAt: '2026-12-01T05:00:00Z', remainingSeats: 0, totalSeats: 100 }),
    aWorkPerformance({ id: 12, startsAt: '2026-12-01T10:30:00Z', remainingSeats: 100, totalSeats: 100 }),
    aWorkPerformance({ id: 13, startsAt: '2026-12-02T15:30:00Z', remainingSeats: 3, totalSeats: 64 }),
    aWorkPerformance({ id: 14, startsAt: '2026-12-03T10:30:00Z' }),
  ],
});

/**
 * 작품 바꾸기(#100)용 작품. 한국 시간으로 11. 30.(월) 19:00, 12. 3.(목) 15:00, 12. 4.(금) 19:00이다.
 * HAMLET과 11. 30.·12. 3.이 겹치고, 12. 1.이 없다. 가장 이른 날(11. 30.)이 아닌 겹치는 날(12. 3.)로 날짜 유지를 본다.
 */
const SEAGULL: WorkSummary = aWork({
  id: 2,
  title: '다락방의 갈매기',
  posterUrl: '/posters/attic-seagull.svg',
  performances: [
    aWorkPerformance({ id: 20, startsAt: '2026-11-30T10:00:00Z', venue: '혜화 다락극장', price: 25000 }),
    aWorkPerformance({ id: 21, startsAt: '2026-12-03T06:00:00Z', venue: '혜화 다락극장', price: 25000 }),
    aWorkPerformance({ id: 22, startsAt: '2026-12-04T10:00:00Z', venue: '혜화 다락극장', price: 25000 }),
  ],
});

/** 작품 바꾸기(#100)용 작품. 한국 시간으로 12. 5.(토) 15:00, 12. 6.(일) 15:00이다. HAMLET·SEAGULL과 겹치는 날이 없다. */
const SISTERS: WorkSummary = aWork({
  id: 3,
  title: '옥상의 세 자매',
  posterUrl: '/posters/rooftop-three-sisters.svg',
  performances: [
    aWorkPerformance({ id: 30, startsAt: '2026-12-05T06:00:00Z', venue: '낙산 옥상극장', price: 20000 }),
    aWorkPerformance({ id: 31, startsAt: '2026-12-06T06:00:00Z', venue: '낙산 옥상극장', price: 20000 }),
  ],
});

/**
 * 기기 시각을 고정한다. 날짜 띠는 오늘 날짜에 '오늘'을 쓰므로, 테스트를 돌리는 날에 따라 글자가 바뀌지 않게 한다.
 * Date만 가짜로 바꾸고 실제 시간만큼 흐르게 해(shouldAdvanceTime) MSW·user-event의 타이머는 그대로 둔다. 테스트가 끝나면 lifecycle이 되돌린다.
 */
function setNow(iso: string) {
  vi.useFakeTimers({ toFake: ['Date'], shouldAdvanceTime: true });
  vi.setSystemTime(new Date(iso));
}

/** 회차 선택 화면(화면 제목이 이름인 영역) */
function screenRegion() {
  return within(screen.getByRole('region', { name: '회차 선택' }));
}

/** 날짜 띠의 날짜 버튼들 */
async function findDateButtons() {
  const group = await screen.findByRole('group', { name: '날짜' });
  return within(group).getAllByRole('button');
}

/** 고른 날짜의 시간 버튼(좌석 선택 화면 링크)들 */
function timeLinks() {
  return within(screen.getByRole('list', { name: '시간' })).getAllByRole('link');
}

/** 날짜 띠에서 골라진(눌린) 날짜 버튼 */
function pressedDate() {
  return within(screen.getByRole('group', { name: '날짜' })).getByRole('button', { pressed: true });
}

/** 위쪽 포스터 줄(이름이 '작품'인 navigation, #100) */
function workStrip() {
  return screen.getByRole('navigation', { name: '작품' });
}

/** 포스터 줄의 작품 링크들(이름 = 작품 제목) */
function workLinks() {
  return within(workStrip()).getAllByRole('link');
}

/** 포스터 줄에서 지금 작품의 링크(aria-current="page") */
function currentWorkLink() {
  return within(workStrip()).getByRole('link', { current: 'page' });
}

/** 응답을 테스트가 풀 때까지 붙잡아 두는 핸들러. 로딩 상태를 검사한다. */
function heldWorks(body: WorkSummary[]) {
  let release!: () => void;
  const released = new Promise<void>((resolve) => (release = resolve));
  server.use(
    http.get(WORKS_PATH, async () => {
      await released;
      return HttpResponse.json(body);
    }),
  );
  return release;
}

describe('작품 화면(회차 선택)', () => {
  beforeEach(() => {
    // 한국 시간 2026. 11. 29.(일) 12:00. HAMLET의 회차는 모두 다음 날부터다.
    setNow('2026-11-29T03:00:00Z');
  });

  it('화면 제목은 "회차 선택"이고, 작품 제목과 포스터(꾸밈 그림), 모든 회차가 같은 장소·가격을 한 번 보여 준다', async () => {
    server.use(worksHandler([aWork({ id: 2, title: '다락방의 갈매기' }), HAMLET]));

    renderApp('/works/1');

    await findDateButtons();
    expect(screen.getByRole('heading', { level: 1, name: '회차 선택' })).toBeInTheDocument();
    expect(screenRegion().getByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(screenRegion().queryByText('다락방의 갈매기')).not.toBeInTheDocument();
    // 작품의 포스터는 위쪽 포스터 줄의 지금 작품 링크 안에 있다(#100에서 작은 포스터 자리를 포스터 줄이 대신함, 결정 0350).
    expectDecorativePoster(currentWorkLink(), '/posters/small-room-hamlet.svg');
    expect(screenRegion().getAllByText('대학로 커튼홀')).toHaveLength(1);
    expect(screenRegion().getAllByText('30,000원')).toHaveLength(1);
    for (const link of timeLinks()) {
      expect(link).not.toHaveTextContent('대학로 커튼홀');
      expect(link).not.toHaveTextContent('30,000원');
    }
  });

  it('날짜 띠에는 회차가 있는 날만 한국 날짜로 순서대로 있고, 처음에는 가장 이른 날이 골라져 있다', async () => {
    server.use(worksHandler([HAMLET]));

    renderApp('/works/1');

    const dates = await findDateButtons();
    // 12. 2.에는 한국 시간 회차가 없다(UTC 12월 2일 15:30은 한국 시간 12월 3일 00:30). 12. 3.의 두 회차는 날짜 버튼 하나다.
    expect(dates.map((date) => date.getAttribute('aria-label'))).toEqual(['11. 30.(월)', '12. 1.(화)', '12. 3.(목)']);
    expect(dates.map((date) => date.getAttribute('aria-pressed'))).toEqual(['true', 'false', 'false']);
  });

  it('날짜 버튼은 위에 요일, 아래에 두 자리 일을 보여 주고, 달이 바뀌는 날에만 "12.1"처럼 달을 붙인다(첫 날에는 붙이지 않는다)', async () => {
    server.use(worksHandler([HAMLET]));

    renderApp('/works/1');

    const [first, monthChanged, sameMonth] = await findDateButtons();
    expect(first).toHaveTextContent(/^월30$/);
    expect(monthChanged).toHaveTextContent(/^화12\.1$/);
    expect(sameMonth).toHaveTextContent(/^목03$/);
  });

  it.each([
    ['한국 시간 11. 30. 00:00(UTC 11. 29. 15:00)이면 11. 30.이 오늘이다', '2026-11-29T15:00:00Z', true],
    ['한국 시간 11. 29. 23:59(UTC 11. 29. 14:59)이면 11. 30.은 오늘이 아니다', '2026-11-29T14:59:00Z', false],
  ])('오늘 회차가 있으면 그 날짜 버튼의 요일 자리에 "오늘"을 쓰고 이름에도 붙인다: %s', async (_name, now, isToday) => {
    setNow(now);
    server.use(worksHandler([HAMLET]));

    renderApp('/works/1');

    const [first, second] = await findDateButtons();
    expect(first).toHaveTextContent(isToday ? /^오늘30$/ : /^월30$/);
    expect(first).toHaveAccessibleName(isToday ? '11. 30.(월) 오늘' : '11. 30.(월)');
    expect(second).toHaveTextContent(/^화12\.1$/);
    expect(second).toHaveAccessibleName('12. 1.(화)');
  });

  it('고른 날짜를 크게 쓰고 그날의 시간 버튼(시:분)을 시간순으로 보여 주며, 다른 날짜를 누르면 그날로 바뀐다', async () => {
    server.use(worksHandler([HAMLET]));
    const { user } = renderApp('/works/1');
    const dates = await findDateButtons();

    expect(screenRegion().getByRole('heading', { name: '11. 30.(월)' })).toBeInTheDocument();
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([['19:3076/100석', '/performances/10']]);

    await user.click(dates[1]);

    expect(dates.map((date) => date.getAttribute('aria-pressed'))).toEqual(['false', 'true', 'false']);
    expect(screenRegion().getByRole('heading', { name: '12. 1.(화)' })).toBeInTheDocument();
    expect(screenRegion().queryByRole('heading', { name: '11. 30.(월)' })).not.toBeInTheDocument();
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['14:00매진', '/performances/11'],
      ['19:30100/100석', '/performances/12'],
    ]);

    await user.click(dates[2]);

    expect(screenRegion().getByRole('heading', { name: '12. 3.(목)' })).toBeInTheDocument();
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['00:303/64석', '/performances/13'],
      ['19:3076/100석', '/performances/14'],
    ]);
  });

  it('시간 버튼의 이름은 날짜와 시간(과 남은 좌석 수)이라, 화면 읽기 프로그램이 어느 날의 회차인지 알 수 있다', async () => {
    server.use(worksHandler([HAMLET]));
    const { user } = renderApp('/works/1');
    const dates = await findDateButtons();

    expect(screen.getByRole('link', { name: '11. 30.(월) 19:30 76/100석(남은 좌석 76석, 전체 100석)' })).toHaveAttribute('href', '/performances/10');
    await user.click(dates[1]);
    expect(screen.getByRole('link', { name: '12. 1.(화) 14:00 매진' })).toHaveAttribute('href', '/performances/11');
  });

  it.each([
    ['장소만 다른 작품', { venue: '혜화 소극장', price: 30000 }, '혜화 소극장', '30,000원'],
    ['가격만 다른 작품', { venue: '대학로 커튼홀', price: 35000 }, '대학로 커튼홀', '35,000원'],
  ])('%s은 시간 버튼마다 그 회차의 장소·가격을 쓰고, 작품 정보에는 쓰지 않는다', async (_name, second, secondVenue, secondPrice) => {
    server.use(
      worksHandler([
        aWork({
          id: 3,
          title: '한여름 밤의 꿈',
          performances: [
            aWorkPerformance({ id: 30, startsAt: '2026-12-01T06:00:00Z', venue: '대학로 커튼홀', price: 30000 }),
            aWorkPerformance({ id: 31, startsAt: '2026-12-01T10:30:00Z', remainingSeats: 0, totalSeats: 64, ...second }),
          ],
        }),
      ]),
    );

    renderApp('/works/3');

    await findDateButtons();
    const [first, next] = timeLinks();
    // 남은 좌석 수(#127)는 시간 바로 아래, 장소·가격은 그 아래다.
    expect(first).toHaveTextContent(/^15:0076\/100석대학로 커튼홀30,000원$/);
    expect(next).toHaveTextContent(new RegExp(`^19:30매진${secondVenue}${secondPrice}$`));
    expect(first).toHaveAccessibleName('12. 1.(화) 15:00 76/100석(남은 좌석 76석, 전체 100석) 대학로 커튼홀 30,000원');
    expect(next).toHaveAccessibleName(`12. 1.(화) 19:30 매진 ${secondVenue} ${secondPrice}`);
    // 장소·가격은 시간 버튼 안에만 있다.
    for (const text of screenRegion().getAllByText(/커튼홀|소극장|원$/)) {
      expect(first.contains(text) || next.contains(text)).toBe(true);
    }
  });

  it('날짜가 많아도(10일) 접거나 "더 보기"를 두지 않고 모두 보여 준다', async () => {
    const performances = Array.from({ length: 10 }, (_, day) =>
      aWorkPerformance({ id: 100 + day, startsAt: `2026-12-${String(day + 1).padStart(2, '0')}T10:30:00Z` }),
    );
    server.use(worksHandler([aWork({ id: 1, performances })]));

    renderApp('/works/1');

    expect(await findDateButtons()).toHaveLength(10);
    expect(screenRegion().queryByRole('button', { name: /더 보기/ })).not.toBeInTheDocument();
  });

  it('시간 버튼을 누르면 그 회차의 좌석 선택 화면으로 간다', async () => {
    saveAccessToken('token-1');
    server.use(worksHandler([HAMLET]), performanceDetailHandler(aPerformanceDetail({ id: 12, title: '작은 방의 햄릿' })));
    const { router, user } = renderApp('/works/1');
    const dates = await findDateButtons();
    await user.click(dates[1]);

    await user.click(timeLinks()[1]);

    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/performances/12');
  });

  it('R6: 로그인하지 않고 시간 버튼을 누르면 로그인 화면으로 가고, 로그인하면 그 회차의 좌석 선택 화면으로 돌아온다', async () => {
    server.use(
      worksHandler([HAMLET]),
      performanceDetailHandler(aPerformanceDetail({ id: 12, title: '작은 방의 햄릿' })),
      http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '관객' })),
    );
    const { router, user } = renderApp('/works/1');
    const dates = await findDateButtons();
    await user.click(dates[1]);

    await user.click(timeLinks()[1]);

    expect(router.state.location.pathname).toBe('/login');
    await user.type(screen.getByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/performances/12');
    expect(getAccessToken()).toBe('token-1');
  });

  it('R6: 로그인하지 않아도 작품 화면을 볼 수 있다', async () => {
    server.use(worksHandler([HAMLET]));

    const { router } = renderApp('/works/1');

    expect(await findDateButtons()).toHaveLength(3);
    expect(router.state.location.pathname).toBe('/works/1');
  });

  it('R6: 저장된 토큰이 있어도 작품 화면의 요청에는 토큰을 붙이지 않는다', async () => {
    saveAccessToken('stale-token');
    let authorization: string | null = 'not-called';
    server.use(
      http.get(WORKS_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json([HAMLET]);
      }),
    );

    renderApp('/works/1');

    await findDateButtons();
    expect(authorization).toBeNull();
  });

  it('posterUrl이 null이거나 불러오지 못하면 기본 이미지를 보여 준다', async () => {
    server.use(worksHandler([{ ...HAMLET, posterUrl: null }, aWork({ id: 2, title: '다락방의 갈매기', posterUrl: '/posters/no-such-file.svg' })]));
    const { router } = renderApp('/works/1');
    await findDateButtons();
    // 작품의 포스터는 위쪽 포스터 줄의 지금 작품 링크 안에 있다(#100, 결정 0350).
    expectDecorativePoster(currentWorkLink(), DEFAULT_POSTER_URL);

    await router.navigate('/works/2');
    await waitFor(() => expect(screenRegion().getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument());
    fireEvent.error(posterIn(currentWorkLink()));

    expectDecorativePoster(currentWorkLink(), DEFAULT_POSTER_URL);
  });

  it.each([
    ['없는 작품 번호', '/works/99'],
    ['숫자가 아닌 주소', '/works/abc'],
  ])('%s면 "요청한 정보를 찾을 수 없습니다."와 "공연 목록" 링크를 보여 주고 날짜·시간은 보여 주지 않는다', async (_name, path) => {
    // 회차가 모두 시작한 작품은 서버가 목록에서 빼므로(R7) 없는 작품과 같다.
    server.use(worksHandler([HAMLET]));

    renderApp(path);

    expect(await screen.findByRole('alert')).toHaveTextContent('요청한 정보를 찾을 수 없습니다.');
    expect(screenRegion().getByRole('link', { name: '공연 목록' })).toHaveAttribute('href', '/');
    expect(screen.queryByRole('group', { name: '날짜' })).not.toBeInTheDocument();
    expect(screen.queryByRole('list', { name: '시간' })).not.toBeInTheDocument();
  });

  it('응답을 받기 전에는 "불러오는 중입니다."를 보여 주고, 받으면 지운다', async () => {
    const release = heldWorks([HAMLET]);
    renderApp('/works/1');

    expect(await screen.findByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(screen.queryByRole('group', { name: '날짜' })).not.toBeInTheDocument();

    release();

    expect(await findDateButtons()).toHaveLength(3);
    expect(screen.queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), '입력한 내용을 확인해 주세요.'],
    ['code 없는 오류 응답', () => new HttpResponse('Internal Server Error', { status: 500 }), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['응답 없음(네트워크 오류)', () => HttpResponse.error(), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
  ])('%s면 code별 안내 문구를 role="alert"로 보여 주고 날짜·시간과 "공연 목록" 링크는 보여 주지 않는다', async (_name, respond, message) => {
    server.use(http.get(WORKS_PATH, respond));

    renderApp('/works/1');

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(screen.queryByRole('group', { name: '날짜' })).not.toBeInTheDocument();
    expect(screenRegion().queryByRole('link', { name: '공연 목록' })).not.toBeInTheDocument();
  });
});

describe('작품 화면: 시간 버튼의 남은 좌석 수(#127)', () => {
  beforeEach(() => {
    // 한국 시간 2026. 11. 29.(일) 12:00. HAMLET의 회차는 모두 다음 날부터다.
    setNow('2026-11-29T03:00:00Z');
  });

  it('시간 버튼마다 받은 값 그대로 "남은 좌석/전체 좌석석"을 시간 아래에 쓰고, 남은 좌석이 0이면 "0/100석" 대신 "매진"을 쓴다', async () => {
    server.use(worksHandler([HAMLET]));
    const { user } = renderApp('/works/1');
    const dates = await findDateButtons();

    expect(timeLinks().map((link) => link.textContent)).toEqual(['19:3076/100석']);

    await user.click(dates[1]);
    expect(timeLinks().map((link) => link.textContent)).toEqual(['14:00매진', '19:30100/100석']);
    // '매진' 버튼에는 '0/100석'이 없다(글자 전체가 '14:00매진'이다).

    await user.click(dates[2]);
    // 전체 좌석은 회차(공연장)마다 받은 값이다.
    expect(timeLinks().map((link) => link.textContent)).toEqual(['00:303/64석', '19:3076/100석']);
  });

  it('접근성 이름에 남은 좌석과 전체 좌석을 구별해 넣고(보이는 글자 포함), 매진이면 "매진"을 넣는다', async () => {
    server.use(worksHandler([HAMLET]));
    const { user } = renderApp('/works/1');
    const dates = await findDateButtons();

    expect(timeLinks()[0]).toHaveAccessibleName('11. 30.(월) 19:30 76/100석(남은 좌석 76석, 전체 100석)');
    await user.click(dates[1]);
    expect(timeLinks().map((link) => link.getAttribute('aria-label'))).toEqual([
      '12. 1.(화) 14:00 매진',
      '12. 1.(화) 19:30 100/100석(남은 좌석 100석, 전체 100석)',
    ]);
  });

  it('"매진" 시간 버튼도 누를 수 있고, 누르면 그 회차의 좌석 선택 화면으로 간다', async () => {
    saveAccessToken('token-1');
    server.use(worksHandler([HAMLET]), performanceDetailHandler(aPerformanceDetail({ id: 11, title: '작은 방의 햄릿' })));
    const { router, user } = renderApp('/works/1');
    await user.click((await findDateButtons())[1]);
    const soldOut = screen.getByRole('link', { name: '12. 1.(화) 14:00 매진' });
    expect(soldOut).toHaveAttribute('href', '/performances/11');
    expect(soldOut).not.toHaveAttribute('aria-disabled');

    await user.click(soldOut);

    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/performances/11');
  });

  it('R6: 로그인하지 않고 "매진" 시간 버튼을 누르면 로그인 화면을 거쳐 그 회차의 좌석 선택 화면으로 간다', async () => {
    server.use(
      worksHandler([HAMLET]),
      performanceDetailHandler(aPerformanceDetail({ id: 11, title: '작은 방의 햄릿' })),
      http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '관객' })),
    );
    const { router, user } = renderApp('/works/1');
    await user.click((await findDateButtons())[1]);

    await user.click(screen.getByRole('link', { name: '12. 1.(화) 14:00 매진' }));

    expect(router.state.location.pathname).toBe('/login');
    await user.type(screen.getByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/performances/11');
  });

  it('숫자는 작품 화면을 열 때 불러온 값이라 날짜·작품을 바꿔도 다시 불러오지 않고, 좌석 선택 화면에서 뒤로 돌아오면 다시 불러온 값을 보여 준다', async () => {
    saveAccessToken('token-1');
    // 처음에는 76/100석, 다음 요청부터는 다른 사용자가 2석을 잡아 74/100석이다.
    let requests = 0;
    server.use(
      http.get(WORKS_PATH, () => {
        requests += 1;
        const remainingSeats = requests === 1 ? 76 : 74;
        return HttpResponse.json([
          { ...HAMLET, performances: HAMLET.performances.map((performance) => ({ ...performance, remainingSeats })) },
          SEAGULL,
        ]);
      }),
      performanceDetailHandler(aPerformanceDetail({ id: 10, title: '작은 방의 햄릿' })),
    );
    const { router, user } = renderApp('/works/1');
    const dates = await findDateButtons();
    expect(timeLinks()[0]).toHaveTextContent('19:3076/100석');

    await user.click(dates[1]);
    await user.click(dates[0]);
    await user.click(within(workStrip()).getByRole('link', { name: '다락방의 갈매기' }));
    await user.click(within(workStrip()).getByRole('link', { name: '작은 방의 햄릿' }));
    await user.click((await findDateButtons())[0]);
    expect(timeLinks()[0]).toHaveTextContent('19:3076/100석');
    expect(requests).toBe(1);

    await user.click(timeLinks()[0]);
    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    await act(() => router.navigate(-1));

    await waitFor(() => expect(timeLinks()[0]).toHaveTextContent('19:3074/100석'));
    expect(requests).toBe(2);
  });
});

/**
 * 포스터 줄이 넘치는 것처럼 요소의 크기를 흉내 낸다. jsdom은 배치를 계산하지 않아 모든 요소의 내용 폭·보이는 폭이 0이다.
 * 모든 요소에 같은 값을 주지만 넘침을 읽는 것은 포스터 줄뿐이다. restoreMocks(vite.config.ts)가 테스트마다 되돌린다.
 * 스크롤 위치(scrollLeft)는 jsdom이 넣은 값을 그대로 기억한다.
 */
function fakeOverflowingStrip(scrollWidth: number, clientWidth: number) {
  vi.spyOn(Element.prototype, 'scrollWidth', 'get').mockReturnValue(scrollWidth);
  vi.spyOn(Element.prototype, 'clientWidth', 'get').mockReturnValue(clientWidth);
}

describe('작품 화면: 위쪽 포스터 줄에서 다른 작품 고르기(#100)', () => {
  beforeEach(() => {
    // 한국 시간 2026. 11. 29.(일) 12:00. 세 작품의 회차는 모두 다음 날부터다.
    setNow('2026-11-29T03:00:00Z');
  });

  it('포스터 줄에는 모든 작품이 서버가 준 순서 그대로 작품 제목을 이름으로 있고, 지금 작품만 골라져 있다(aria-current)', async () => {
    // 서버 순서를 id나 날짜 순서와 다르게 준다. 화면은 다시 정렬하지 않는다.
    server.use(worksHandler([SISTERS, HAMLET, SEAGULL]));

    renderApp('/works/1');

    await findDateButtons();
    const links = workLinks();
    expect(links).toHaveLength(3);
    for (const [index, work] of [SISTERS, HAMLET, SEAGULL].entries()) {
      expect(links[index]).toHaveAccessibleName(work.title);
      expectDecorativePoster(links[index], work.posterUrl!);
    }
    expect(links.map((link) => link.getAttribute('aria-current'))).toEqual([null, 'page', null]);
    expect(currentWorkLink()).toHaveAccessibleName('작은 방의 햄릿');
    // 다른 작품의 제목은 글자로 보이지 않는다(포스터만 있고, 이름은 화면 읽기 프로그램용이다).
    expect(screenRegion().queryByText('옥상의 세 자매')).not.toBeInTheDocument();
  });

  it('다른 작품의 포스터를 누르면 주소가 그 작품으로 바뀌고, 제목·장소·날짜 띠·시간이 그 작품의 것이 되며, 고른 날짜가 그 작품에도 있으면 그 날짜를 유지한다', async () => {
    server.use(worksHandler([HAMLET, SEAGULL, SISTERS]));
    const { router, user } = renderApp('/works/1');
    const dates = await findDateButtons();
    await user.click(dates[2]);
    expect(pressedDate()).toHaveAccessibleName('12. 3.(목)');

    await user.click(within(workStrip()).getByRole('link', { name: '다락방의 갈매기' }));

    expect(router.state.location.pathname).toBe('/works/2');
    expect(router.state.location.search).toBe('?date=2026-12-03');
    expect(screenRegion().getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument();
    expect(screenRegion().queryByRole('heading', { level: 2, name: '작은 방의 햄릿' })).not.toBeInTheDocument();
    expect(screenRegion().getByText('혜화 다락극장')).toBeInTheDocument();
    expect(screenRegion().getByText('25,000원')).toBeInTheDocument();
    expect((await findDateButtons()).map((date) => date.getAttribute('aria-label'))).toEqual(['11. 30.(월)', '12. 3.(목)', '12. 4.(금)']);
    // 가장 이른 날(11. 30.)이 아니라 고른 날짜(12. 3.)가 그대로 골라져 있다.
    expect(pressedDate()).toHaveAccessibleName('12. 3.(목)');
    expect(screenRegion().getByRole('heading', { level: 3, name: '12. 3.(목)' })).toBeInTheDocument();
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([['15:0076/100석', '/performances/21']]);
    expect(currentWorkLink()).toHaveAccessibleName('다락방의 갈매기');
  });

  it.each([
    ['고른 날짜(12. 1.)가 바꾼 작품에 없으면 그 작품의 가장 이른 날을 고른다', '/works/1', 1, '옥상의 세 자매', '/works/3', '2026-12-05', '12. 5.(토)', '/performances/30'],
    ['바꾼 작품과 겹치는 날이 없는 날짜(12. 5.)에서 돌아와도 가장 이른 날이다', '/works/3', 0, '작은 방의 햄릿', '/works/1', '2026-11-30', '11. 30.(월)', '/performances/10'],
  ])('%s', async (_name, start, dateIndex, target, targetPath, expectedKey, expectedDate, expectedHref) => {
    server.use(worksHandler([HAMLET, SEAGULL, SISTERS]));
    const { router, user } = renderApp(start);
    await user.click((await findDateButtons())[dateIndex]);

    await user.click(within(workStrip()).getByRole('link', { name: target }));

    expect(router.state.location.pathname).toBe(targetPath);
    // 주소에도 화면에 골라진 날짜(그 작품의 가장 이른 날)가 담긴다. 뒤로·앞으로가기로 돌아와도 같은 날짜다.
    expect(router.state.location.search).toBe(`?date=${expectedKey}`);
    expect(screenRegion().getByRole('heading', { level: 2, name: target })).toBeInTheDocument();
    expect(pressedDate()).toHaveAccessibleName(expectedDate);
    expect(timeLinks()[0]).toHaveAttribute('href', expectedHref);
    // 오류가 아니므로 안내 문구는 없다.
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('주소의 날짜(?date=)가 있으면 그 날짜를 고른 채로 보여 준다', async () => {
    server.use(worksHandler([HAMLET]));

    renderApp('/works/1?date=2026-12-03');

    await findDateButtons();
    expect(pressedDate()).toHaveAccessibleName('12. 3.(목)');
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['00:303/64석', '/performances/13'],
      ['19:3076/100석', '/performances/14'],
    ]);
  });

  it.each([
    ['그날 회차가 없는 날짜', '?date=2026-12-02'],
    ['지난 날짜', '?date=2026-11-01'],
    ['형식이 다른 날짜', '?date=2026-12-3'],
    ['날짜가 아닌 값', '?date=abc'],
    ['빈 값', '?date='],
  ])('주소의 날짜가 %s면 오류 문구 없이 가장 이른 날을 고른다', async (_name, search) => {
    server.use(worksHandler([HAMLET]));

    renderApp(`/works/1${search}`);

    await findDateButtons();
    expect(pressedDate()).toHaveAccessibleName('11. 30.(월)');
    expect(timeLinks()[0]).toHaveAttribute('href', '/performances/10');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('날짜를 고르면 주소에 담기지만 방문 기록에는 쌓이지 않아, 뒤로가기는 날짜를 되돌리지 않고 앞 화면(공연 목록)으로 간다', async () => {
    server.use(worksHandler([HAMLET, SEAGULL]));
    const { router, user } = renderApp(['/', '/works/1']);
    const dates = await findDateButtons();

    await user.click(dates[1]);
    expect(router.state.location.search).toBe('?date=2026-12-01');
    await user.click(dates[2]);
    expect(router.state.location.search).toBe('?date=2026-12-03');

    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/');
    expect(await screen.findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
  });

  it('작품을 바꾸면 방문 기록에 쌓여, 뒤로가기는 이전 작품과 그때 고른 날짜로, 앞으로가기는 바꾼 작품과 그 날짜로 간다', async () => {
    server.use(worksHandler([HAMLET, SEAGULL, SISTERS]));
    const { router, user } = renderApp('/works/1');
    await user.click((await findDateButtons())[2]);
    await user.click(within(workStrip()).getByRole('link', { name: '다락방의 갈매기' }));
    await user.click((await findDateButtons())[2]);
    expect(pressedDate()).toHaveAccessibleName('12. 4.(금)');

    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/works/1');
    expect(screenRegion().getByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(currentWorkLink()).toHaveAccessibleName('작은 방의 햄릿');
    expect(pressedDate()).toHaveAccessibleName('12. 3.(목)');

    await act(() => router.navigate(1));

    expect(router.state.location.pathname).toBe('/works/2');
    expect(screenRegion().getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument();
    expect(pressedDate()).toHaveAccessibleName('12. 4.(금)');
  });

  it('포스터 줄에서 지금 작품을 다시 눌러도 방문 기록은 쌓이지 않는다', async () => {
    server.use(worksHandler([HAMLET, SEAGULL]));
    const { router, user } = renderApp(['/', '/works/1']);
    await findDateButtons();

    await user.click(currentWorkLink());
    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/');
  });

  it('시간을 눌러 좌석 선택 화면에 갔다가 뒤로 돌아오면 고른 날짜가 그대로다', async () => {
    saveAccessToken('token-1');
    server.use(worksHandler([HAMLET]), performanceDetailHandler(aPerformanceDetail({ id: 14, title: '작은 방의 햄릿' })));
    const { router, user } = renderApp('/works/1');
    await user.click((await findDateButtons())[2]);
    await user.click(timeLinks()[1]);
    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();

    await act(() => router.navigate(-1));

    expect(router.state.location.pathname).toBe('/works/1');
    expect(await findDateButtons()).toHaveLength(3);
    expect(pressedDate()).toHaveAccessibleName('12. 3.(목)');
    expect(timeLinks().map((link) => link.getAttribute('href'))).toEqual(['/performances/13', '/performances/14']);
  });

  it('작품을 바꿔도 작품 목록을 다시 불러오지 않고("불러오는 중입니다." 없음), 누른 포스터에 초점이 남는다', async () => {
    let requests = 0;
    server.use(
      http.get(WORKS_PATH, () => {
        requests += 1;
        return HttpResponse.json([HAMLET, SEAGULL]);
      }),
    );
    const { user } = renderApp('/works/1');
    await findDateButtons();

    const seagull = within(workStrip()).getByRole('link', { name: '다락방의 갈매기' });
    await user.click(seagull);

    expect(screenRegion().getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument();
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
    expect(requests).toBe(1);
    expect(currentWorkLink()).toHaveFocus();
  });

  it('포스터 줄이 넘치면 화살표(이전 작품 보기·다음 작품 보기)가 보이고, 끝에 닿은 쪽은 누를 수 없으며, 누르면 그쪽으로 넘긴다', async () => {
    // 포스터 줄의 내용 폭 1000px, 보이는 폭 400px: 600px만큼 넘길 수 있다.
    fakeOverflowingStrip(1000, 400);
    server.use(worksHandler([HAMLET, SEAGULL, SISTERS]));
    const { user } = renderApp('/works/1');
    await findDateButtons();
    const strip = within(workStrip()).getByRole('list');
    const previous = within(workStrip()).getByRole('button', { name: '이전 작품 보기' });
    const next = within(workStrip()).getByRole('button', { name: '다음 작품 보기' });

    // 처음에는 맨 앞이라 앞으로는 넘길 수 없다.
    expect(previous).toBeDisabled();
    expect(next).toBeEnabled();

    await user.click(next);
    expect(strip.scrollLeft).toBeGreaterThan(0);
    expect(previous).toBeEnabled();

    // 끝까지 넘기면 더 넘길 수 없다. 끝에서 막히지 않는 결함에도 테스트가 멈추지 않도록 누르는 횟수에 상한을 둔다.
    for (let clicks = 0; clicks < 10 && !(next as HTMLButtonElement).disabled; clicks += 1) await user.click(next);
    expect(next).toBeDisabled();
    expect(strip.scrollLeft).toBe(600);
    expect(previous).toBeEnabled();

    for (let clicks = 0; clicks < 10 && !(previous as HTMLButtonElement).disabled; clicks += 1) await user.click(previous);
    expect(previous).toBeDisabled();
    expect(strip.scrollLeft).toBe(0);
    expect(next).toBeEnabled();
  });

  it('키보드로 화살표를 눌러 끝에 닿으면 그 화살표는 누를 수 없게 되고, 키보드 초점은 반대쪽 화살표로 옮겨 간다(초점이 문서 처음으로 빠지지 않는다)', async () => {
    fakeOverflowingStrip(1000, 400);
    server.use(worksHandler([HAMLET, SEAGULL, SISTERS]));
    const { user } = renderApp('/works/1');
    await findDateButtons();
    const previous = within(workStrip()).getByRole('button', { name: '이전 작품 보기' });
    const next = within(workStrip()).getByRole('button', { name: '다음 작품 보기' });

    next.focus();
    // 600px을 보이는 폭의 80%(320px)씩 넘기므로 두 번이면 끝이다.
    await user.keyboard('{Enter}');
    expect(next).toHaveFocus();
    await user.keyboard('{Enter}');

    expect(next).toBeDisabled();
    expect(previous).toHaveFocus();

    await user.keyboard('{Enter}');
    expect(previous).toHaveFocus();
    await user.keyboard('{Enter}');

    expect(previous).toBeDisabled();
    expect(next).toHaveFocus();
  });

  it('포스터 줄이 넘치지 않으면 화살표를 두지 않는다', async () => {
    server.use(worksHandler([HAMLET, SEAGULL, SISTERS]));

    renderApp('/works/1');

    await findDateButtons();
    expect(workLinks()).toHaveLength(3);
    expect(within(workStrip()).queryByRole('button')).not.toBeInTheDocument();
  });

  it.each([
    ['없는 작품 번호', () => worksHandler([HAMLET, SEAGULL]), '/works/99'],
    ['오류 응답', () => http.get(WORKS_PATH, () => problem(500, 'INTERNAL_ERROR')), '/works/1'],
  ])('%s면 포스터 줄을 보여 주지 않는다(안내 문구만)', async (_name, handler, path) => {
    server.use(handler());

    renderApp(path);

    expect(await screen.findByRole('alert')).toBeInTheDocument();
    expect(screen.queryByRole('navigation', { name: '작품' })).not.toBeInTheDocument();
  });
});
