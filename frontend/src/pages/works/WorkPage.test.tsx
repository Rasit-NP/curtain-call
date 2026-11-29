import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import type { WorkSummary } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aPerformanceDetail, aWork, aWorkPerformance } from '../../test/data';
import { performanceDetailHandler, problem, WORKS_PATH, worksHandler } from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

/**
 * 회차가 다섯인 작품. 한국 시간으로 11. 30.(월) 19:30, 12. 1.(화) 14:00·19:30, 12. 3.(목) 00:30·19:30이다.
 * 12. 3.의 두 회차는 UTC로는 12월 2일과 3일이라, UTC가 아니라 한국 날짜로 하루로 묶는지 본다. 모든 회차가 대학로 커튼홀·30,000원이다.
 */
const HAMLET: WorkSummary = aWork({
  id: 1,
  title: '작은 방의 햄릿',
  posterUrl: '/posters/small-room-hamlet.svg',
  performances: [
    aWorkPerformance({ id: 10, startsAt: '2026-11-30T10:30:00Z' }),
    aWorkPerformance({ id: 11, startsAt: '2026-12-01T05:00:00Z' }),
    aWorkPerformance({ id: 12, startsAt: '2026-12-01T10:30:00Z' }),
    aWorkPerformance({ id: 13, startsAt: '2026-12-02T15:30:00Z' }),
    aWorkPerformance({ id: 14, startsAt: '2026-12-03T10:30:00Z' }),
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
    expectDecorativePoster(screen.getByRole('region', { name: '회차 선택' }), '/posters/small-room-hamlet.svg');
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
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([['19:30', '/performances/10']]);

    await user.click(dates[1]);

    expect(dates.map((date) => date.getAttribute('aria-pressed'))).toEqual(['false', 'true', 'false']);
    expect(screenRegion().getByRole('heading', { name: '12. 1.(화)' })).toBeInTheDocument();
    expect(screenRegion().queryByRole('heading', { name: '11. 30.(월)' })).not.toBeInTheDocument();
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['14:00', '/performances/11'],
      ['19:30', '/performances/12'],
    ]);

    await user.click(dates[2]);

    expect(screenRegion().getByRole('heading', { name: '12. 3.(목)' })).toBeInTheDocument();
    expect(timeLinks().map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['00:30', '/performances/13'],
      ['19:30', '/performances/14'],
    ]);
  });

  it('시간 버튼의 이름은 날짜와 시간이라, 화면 읽기 프로그램이 어느 날의 회차인지 알 수 있다', async () => {
    server.use(worksHandler([HAMLET]));
    const { user } = renderApp('/works/1');
    const dates = await findDateButtons();

    expect(screen.getByRole('link', { name: '11. 30.(월) 19:30' })).toHaveAttribute('href', '/performances/10');
    await user.click(dates[1]);
    expect(screen.getByRole('link', { name: '12. 1.(화) 14:00' })).toHaveAttribute('href', '/performances/11');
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
            aWorkPerformance({ id: 31, startsAt: '2026-12-01T10:30:00Z', ...second }),
          ],
        }),
      ]),
    );

    renderApp('/works/3');

    await findDateButtons();
    const [first, next] = timeLinks();
    expect(first).toHaveTextContent(/^15:00대학로 커튼홀30,000원$/);
    expect(next).toHaveTextContent(new RegExp(`^19:30${secondVenue}${secondPrice}$`));
    expect(first).toHaveAccessibleName('12. 1.(화) 15:00 대학로 커튼홀 30,000원');
    expect(next).toHaveAccessibleName(`12. 1.(화) 19:30 ${secondVenue} ${secondPrice}`);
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
    expectDecorativePoster(screen.getByRole('region', { name: '회차 선택' }), DEFAULT_POSTER_URL);

    await router.navigate('/works/2');
    await waitFor(() => expect(screenRegion().getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument());
    fireEvent.error(posterIn(screen.getByRole('region', { name: '회차 선택' })));

    expectDecorativePoster(screen.getByRole('region', { name: '회차 선택' }), DEFAULT_POSTER_URL);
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
