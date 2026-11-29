import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { aWork, aWorkPerformance } from '../test/data';
import { WORKS_PATH } from '../test/handlers';
import { server } from '../test/server';
import { getWorks } from './works';

describe('작품별 공연 목록 API', () => {
  it('GET /api/works로 작품과 그 회차를 불러와 받은 순서대로 돌려준다', async () => {
    const works = [
      aWork({ id: 2, title: '다락방의 갈매기', performances: [aWorkPerformance({ id: 21 }), aWorkPerformance({ id: 20 })] }),
      aWork({ id: 1, title: '작은 방의 햄릿', posterUrl: null }),
    ];
    server.use(http.get(WORKS_PATH, () => HttpResponse.json(works)));

    await expect(getWorks()).resolves.toEqual(works);
  });

  it('R6: 작품별 공연 목록 요청에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다', async () => {
    saveAccessToken('stale-token');
    let authorization: string | null = 'not-called';
    server.use(
      http.get(WORKS_PATH, ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json([]);
      }),
    );

    await getWorks();

    expect(authorization).toBeNull();
  });
});
