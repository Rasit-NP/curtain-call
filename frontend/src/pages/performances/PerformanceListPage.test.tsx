import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { WorkSummary } from '../../api/types';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aPerformanceDetail, aWork, aWorkPerformance } from '../../test/data';
import { performanceDetailHandler, problem, WORKS_PATH, worksHandler } from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

/** 화면 본문(main). 공통 헤더의 메뉴와 섞이지 않게 목록은 여기서 찾는다. */
function page() {
  return within(screen.getByRole('main'));
}

/** 작품 카드들. 카드는 작품 제목이 이름인 article이다. */
function findWorkCards() {
  return page().findAllByRole('article');
}

/** 카드 안의 회차 버튼(링크)들 */
function sessionLinks(card: HTMLElement) {
  return within(card).getAllByRole('link');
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

describe('공연 목록 화면(작품별)', () => {
  it('작품마다 카드 하나를 서버가 준 순서 그대로 보여 주고, 카드에 제목·장소·가격과 연도를 뺀 일시(한국 시간)의 회차 버튼이 있다', async () => {
    // 화면이 다시 정렬하지 않는지 보려고, 회차가 더 늦은 작품을 먼저 준다.
    server.use(
      worksHandler([
        aWork({
          id: 2,
          title: '다락방의 갈매기',
          posterUrl: '/posters/attic-seagull.svg',
          // UTC 15:30은 한국 시간으로 다음 날 00:30이다.
          performances: [aWorkPerformance({ id: 21, startsAt: '2027-01-15T15:30:00Z', venue: '혜화 소극장', price: 45000 })],
        }),
        aWork({
          id: 1,
          title: '작은 방의 햄릿',
          performances: [
            aWorkPerformance({ id: 11, startsAt: '2026-12-01T10:30:00Z' }),
            aWorkPerformance({ id: 10, startsAt: '2026-11-30T10:30:00Z' }),
          ],
        }),
      ]),
    );

    renderApp('/');

    const cards = await findWorkCards();
    expect(cards).toHaveLength(2);
    expect(screen.getByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();

    expect(within(cards[0]).getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument();
    expect(cards[0]).toHaveTextContent('혜화 소극장');
    expect(cards[0]).toHaveTextContent('45,000원');
    expect(sessionLinks(cards[0]).map((link) => link.textContent)).toEqual(['1. 16.(토) 00:30']);

    expect(within(cards[1]).getByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(cards[1]).toHaveTextContent('대학로 커튼홀');
    expect(cards[1]).toHaveTextContent('30,000원');
    expect(sessionLinks(cards[1]).map((link) => link.textContent)).toEqual(['12. 1.(화) 19:30', '11. 30.(월) 19:30']);

    // 회차 버튼에는 연도를 쓰지 않는다(다른 화면의 일시 형식은 그대로, spec 7.5).
    expect(page().getByRole('list', { name: '공연 목록' })).not.toHaveTextContent(/20\d\d\./);
  });

  it('회차 버튼만 링크다: 카드 전체·제목·포스터는 링크가 아니고, 회차 버튼은 그 회차의 좌석 선택 화면(/performances/{id}) 주소다', async () => {
    server.use(
      worksHandler([
        aWork({ id: 1, title: '작은 방의 햄릿', performances: [aWorkPerformance({ id: 10 }), aWorkPerformance({ id: 11 })] }),
        aWork({ id: 2, title: '다락방의 갈매기', performances: [aWorkPerformance({ id: 21 })] }),
      ]),
    );

    renderApp('/');

    const cards = await findWorkCards();
    const links = page().getAllByRole('link');
    expect(links).toHaveLength(3);
    expect(links.map((link) => link.getAttribute('href'))).toEqual(['/performances/10', '/performances/11', '/performances/21']);
    for (const link of links) {
      expect(within(link).queryByRole('heading')).not.toBeInTheDocument();
      expect(within(link).queryByRole('presentation')).not.toBeInTheDocument();
    }
    expect(sessionLinks(cards[0])).toHaveLength(2);
    expect(sessionLinks(cards[1])).toHaveLength(1);
  });

  it('회차 버튼의 이름은 작품 제목과 일시라, 화면 읽기 프로그램이 어느 작품의 어느 회차인지 알 수 있다', async () => {
    server.use(
      worksHandler([
        aWork({ id: 1, title: '작은 방의 햄릿', performances: [aWorkPerformance({ id: 10, startsAt: '2026-11-30T10:30:00Z' })] }),
        aWork({ id: 2, title: '다락방의 갈매기', performances: [aWorkPerformance({ id: 21, startsAt: '2026-11-30T10:30:00Z' })] }),
      ]),
    );

    renderApp('/');

    await findWorkCards();
    expect(page().getByRole('link', { name: '작은 방의 햄릿 11. 30.(월) 19:30' })).toHaveAttribute('href', '/performances/10');
    expect(page().getByRole('link', { name: '다락방의 갈매기 11. 30.(월) 19:30' })).toHaveAttribute('href', '/performances/21');
  });

  it('회차가 많아도 접거나 "더 보기"를 두지 않고 모두 서버 순서대로 보여 준다', async () => {
    const performances = Array.from({ length: 10 }, (_, day) =>
      aWorkPerformance({ id: 100 + day, startsAt: `2026-12-${String(day + 1).padStart(2, '0')}T10:30:00Z` }),
    );
    server.use(worksHandler([aWork({ performances })]));

    renderApp('/');

    const [card] = await findWorkCards();
    expect(sessionLinks(card).map((link) => link.getAttribute('href'))).toEqual(
      performances.map((performance) => `/performances/${performance.id}`),
    );
    expect(page().queryByRole('button')).not.toBeInTheDocument();
  });

  it('회차마다 장소·가격이 모두 같으면 장소·가격을 카드에 한 번만 쓰고 회차 버튼에는 쓰지 않는다', async () => {
    server.use(
      worksHandler([
        aWork({
          performances: [
            aWorkPerformance({ id: 10, startsAt: '2026-11-30T10:30:00Z', venue: '대학로 커튼홀', price: 30000 }),
            aWorkPerformance({ id: 11, startsAt: '2026-12-01T10:30:00Z', venue: '대학로 커튼홀', price: 30000 }),
            aWorkPerformance({ id: 12, startsAt: '2026-12-02T10:30:00Z', venue: '대학로 커튼홀', price: 30000 }),
          ],
        }),
      ]),
    );

    renderApp('/');

    const [card] = await findWorkCards();
    expect(within(card).getAllByText('대학로 커튼홀')).toHaveLength(1);
    expect(within(card).getAllByText('30,000원')).toHaveLength(1);
    for (const link of sessionLinks(card)) {
      expect(link).not.toHaveTextContent('대학로 커튼홀');
      expect(link).not.toHaveTextContent('30,000원');
    }
    expect(page().getByRole('link', { name: '작은 방의 햄릿 12. 1.(화) 19:30' })).toBeInTheDocument();
  });

  it.each([
    ['장소만 다른 작품', { venue: '혜화 소극장', price: 30000 }, '혜화 소극장', '30,000원'],
    ['가격만 다른 작품', { venue: '대학로 커튼홀', price: 45000 }, '대학로 커튼홀', '45,000원'],
  ])('%s은 회차 버튼마다 그 회차의 장소·가격을 쓰고, 카드에는 따로 쓰지 않는다', async (_name, second, secondVenue, secondPrice) => {
    server.use(
      worksHandler([
        aWork({
          performances: [
            aWorkPerformance({ id: 10, startsAt: '2026-11-30T10:30:00Z', venue: '대학로 커튼홀', price: 30000 }),
            aWorkPerformance({ id: 11, startsAt: '2026-12-01T10:30:00Z', ...second }),
          ],
        }),
      ]),
    );

    renderApp('/');

    const [card] = await findWorkCards();
    const [first, next] = sessionLinks(card);
    expect(first).toHaveTextContent('11. 30.(월) 19:30');
    expect(first).toHaveTextContent('대학로 커튼홀');
    expect(first).toHaveTextContent('30,000원');
    expect(next).toHaveTextContent('12. 1.(화) 19:30');
    expect(next).toHaveTextContent(secondVenue);
    expect(next).toHaveTextContent(secondPrice);
    // 장소·가격은 회차 버튼 안에만 있다(카드에 한 번 더 쓰지 않는다).
    expect(within(card).getAllByText('대학로 커튼홀').every((text) => first.contains(text) || next.contains(text))).toBe(true);
    expect(within(card).getAllByText(/원$/).every((text) => first.contains(text) || next.contains(text))).toBe(true);
    // 화면 읽기 프로그램도 회차마다 장소·가격을 듣는다.
    expect(first).toHaveAccessibleName('작은 방의 햄릿 11. 30.(월) 19:30 대학로 커튼홀 30,000원');
    expect(next).toHaveAccessibleName(`작은 방의 햄릿 12. 1.(화) 19:30 ${secondVenue} ${secondPrice}`);
  });

  it('작품마다 카드에 posterUrl의 포스터를 대체 글 없이(꾸밈 그림) 보여 준다', async () => {
    server.use(
      worksHandler([
        aWork({ id: 1, title: '작은 방의 햄릿', posterUrl: '/posters/small-room-hamlet.svg' }),
        aWork({ id: 2, title: '다락방의 갈매기', posterUrl: '/posters/attic-seagull.svg' }),
      ]),
    );

    renderApp('/');

    const cards = await findWorkCards();
    expectDecorativePoster(cards[0], '/posters/small-room-hamlet.svg');
    expectDecorativePoster(cards[1], '/posters/attic-seagull.svg');
    // 포스터가 카드 이름에 끼지 않는다(제목을 두 번 읽지 않음).
    expect(cards[0]).toHaveAccessibleName('작은 방의 햄릿');
  });

  it('posterUrl이 null인 작품은 기본 이미지를 보여 준다', async () => {
    server.use(worksHandler([aWork({ title: '이름 없는 공연', posterUrl: null })]));

    renderApp('/');

    const card = await page().findByRole('article', { name: '이름 없는 공연' });
    expectDecorativePoster(card, DEFAULT_POSTER_URL);
  });

  it('포스터를 불러오지 못하면 기본 이미지로 바꾼다', async () => {
    server.use(worksHandler([aWork({ posterUrl: '/posters/no-such-file.svg' })]));
    renderApp('/');
    const card = await page().findByRole('article', { name: '작은 방의 햄릿' });

    fireEvent.error(posterIn(card));

    expectDecorativePoster(card, DEFAULT_POSTER_URL);
  });

  it('회차 버튼을 누르면 그 회차의 좌석 선택 화면으로 간다', async () => {
    // 좌석 선택 화면은 로그인이 필요하고(가드), 들어가면 공연 상세를 불러온다.
    saveAccessToken('token-1');
    server.use(
      worksHandler([aWork({ title: '한여름 밤의 꿈', performances: [aWorkPerformance({ id: 7 }), aWorkPerformance({ id: 8 })] })]),
      performanceDetailHandler(aPerformanceDetail({ id: 8, title: '한여름 밤의 꿈' })),
    );
    const { router, user } = renderApp('/');
    const [card] = await findWorkCards();

    await user.click(sessionLinks(card)[1]);

    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/performances/8');
  });

  it('R6: 로그인하지 않고 회차 버튼을 누르면 로그인 화면으로 가고, 로그인하면 그 회차의 좌석 선택 화면으로 돌아온다', async () => {
    server.use(
      worksHandler([aWork({ title: '한여름 밤의 꿈', performances: [aWorkPerformance({ id: 7 }), aWorkPerformance({ id: 8 })] })]),
      performanceDetailHandler(aPerformanceDetail({ id: 8, title: '한여름 밤의 꿈' })),
      http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '관객' })),
    );
    const { router, user } = renderApp('/');
    const [card] = await findWorkCards();

    await user.click(sessionLinks(card)[1]);

    expect(router.state.location.pathname).toBe('/login');
    await user.type(screen.getByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    expect(await screen.findByRole('heading', { level: 1, name: '좌석 선택' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/performances/8');
    expect(getAccessToken()).toBe('token-1');
  });

  it('R6: 로그인하지 않아도 공연 목록을 볼 수 있다', async () => {
    server.use(worksHandler([aWork({ title: '작은 방의 햄릿' })]));

    const { router } = renderApp('/');

    expect(await screen.findByRole('heading', { name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });

  it('응답을 받기 전에는 "불러오는 중입니다."를 보여 주고, 받으면 지운다', async () => {
    const release = heldWorks([aWork({ title: '작은 방의 햄릿' })]);
    renderApp('/');

    expect(await screen.findByRole('status')).toHaveTextContent('불러오는 중입니다.');
    expect(page().queryByRole('article')).not.toBeInTheDocument();

    release();

    expect(await screen.findByRole('heading', { name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(screen.queryByText('불러오는 중입니다.')).not.toBeInTheDocument();
  });

  it('작품이 없으면 "예정된 공연이 없습니다."를 보여 준다', async () => {
    server.use(worksHandler([]));

    renderApp('/');

    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
    expect(page().queryByRole('list')).not.toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), '입력한 내용을 확인해 주세요.'],
    ['code 없는 오류 응답', () => new HttpResponse('Internal Server Error', { status: 500 }), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['응답 없음(네트워크 오류)', () => HttpResponse.error(), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
  ])('%s면 code별 안내 문구를 role="alert"로 보여 주고 목록·빈 목록 문구는 보여 주지 않는다', async (_name, respond, message) => {
    server.use(http.get(WORKS_PATH, respond));

    renderApp('/');

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(screen.queryByRole('status')).not.toBeInTheDocument();
    expect(page().queryByRole('list')).not.toBeInTheDocument();
  });

  it('R6: 저장된 토큰이 있어도 공연 목록 화면의 요청에는 토큰을 붙이지 않는다', async () => {
    saveAccessToken('stale-token');
    let authorization: string | null = 'not-called';
    server.use(
      http.get(WORKS_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json([]);
      }),
    );

    renderApp('/');

    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
    expect(authorization).toBeNull();
  });
});
