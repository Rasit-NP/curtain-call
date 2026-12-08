import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { WorkSummary } from '../../api/types';
import { saveAccessToken } from '../../auth/tokenStorage';
import { DEFAULT_POSTER_URL } from '../../components/Poster';
import { aWork, aWorkPerformance } from '../../test/data';
import { problem, WORKS_PATH, worksHandler } from '../../test/handlers';
import { expectDecorativePoster, posterIn } from '../../test/poster';
import { renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

/** 화면 본문(main). 공통 헤더의 메뉴와 섞이지 않게 목록은 여기서 찾는다. */
function page() {
  return within(screen.getByRole('main'));
}

/** 작품 카드들. 카드 전체가 작품 화면 링크다. */
function findWorkCards() {
  return page().findAllByRole('link');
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
  it('작품마다 카드 하나를 서버가 준 순서 그대로 보여 주고, 카드에는 포스터와 제목만 있다', async () => {
    // 화면이 다시 정렬하지 않는지 보려고 id가 큰 작품을 먼저 준다.
    server.use(
      worksHandler([
        aWork({
          id: 2,
          title: '다락방의 갈매기',
          posterUrl: '/posters/attic-seagull.svg',
          performances: [aWorkPerformance({ id: 21, startsAt: '2026-11-30T11:00:00Z', venue: '혜화 소극장', price: 25000 })],
        }),
        aWork({
          id: 1,
          title: '작은 방의 햄릿',
          performances: [aWorkPerformance({ id: 11, startsAt: '2026-12-01T10:30:00Z', venue: '대학로 커튼홀', price: 30000 })],
        }),
      ]),
    );

    renderApp('/');

    const cards = await findWorkCards();
    expect(screen.getByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    expect(cards).toHaveLength(2);
    expect(within(cards[0]).getByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument();
    expect(within(cards[1]).getByRole('heading', { level: 2, name: '작은 방의 햄릿' })).toBeInTheDocument();
    expect(cards[0]).toHaveTextContent(/^다락방의 갈매기$/);
    expect(cards[1]).toHaveTextContent(/^작은 방의 햄릿$/);
    // 장소·가격·일시는 목록에 없다(작품 화면에서 본다).
    const list = page().getByRole('list', { name: '공연 목록' });
    for (const hidden of ['혜화 소극장', '대학로 커튼홀', '25,000원', '30,000원', '11. 30.', '19:30']) {
      expect(list).not.toHaveTextContent(hidden);
    }
  });

  it('카드 전체가 작품 화면(/works/{id}) 링크이고 이름은 작품 제목이며, 누르면 그 작품의 회차 선택 화면이 보인다', async () => {
    server.use(
      worksHandler([
        aWork({ id: 1, title: '작은 방의 햄릿' }),
        aWork({ id: 2, title: '다락방의 갈매기', performances: [aWorkPerformance({ id: 21 })] }),
      ]),
    );
    const { router, user } = renderApp('/');

    const cards = await findWorkCards();
    expect(cards.map((card) => card.getAttribute('href'))).toEqual(['/works/1', '/works/2']);
    expect(cards[1]).toHaveAccessibleName('다락방의 갈매기');

    await user.click(cards[1]);

    expect(await screen.findByRole('heading', { level: 1, name: '회차 선택' })).toBeInTheDocument();
    // 회차 선택 제목은 작품 목록을 받기 전(불러오는 중)에도 있다. 작품 제목은 받은 뒤에 그리므로 따로 기다린다(#192).
    expect(await screen.findByRole('heading', { level: 2, name: '다락방의 갈매기' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/works/2');
  });

  it('작품마다 카드 링크 안에 posterUrl의 포스터를 대체 글 없이(꾸밈 그림) 보여 주고, 링크 이름에 끼지 않는다', async () => {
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
    expect(cards[0]).toHaveAccessibleName('작은 방의 햄릿');
  });

  it('posterUrl이 null인 작품은 기본 이미지를 보여 준다', async () => {
    server.use(worksHandler([aWork({ title: '이름 없는 공연', posterUrl: null })]));

    renderApp('/');

    const card = await page().findByRole('link', { name: '이름 없는 공연' });
    expectDecorativePoster(card, DEFAULT_POSTER_URL);
  });

  it('포스터를 불러오지 못하면 기본 이미지로 바꾼다', async () => {
    server.use(worksHandler([aWork({ posterUrl: '/posters/no-such-file.svg' })]));
    renderApp('/');
    const card = await page().findByRole('link', { name: '작은 방의 햄릿' });

    fireEvent.error(posterIn(card));

    expectDecorativePoster(card, DEFAULT_POSTER_URL);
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
    expect(page().queryByRole('link')).not.toBeInTheDocument();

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
