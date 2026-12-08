import { screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { getAccessToken, saveAccessToken } from '../../auth/tokenStorage';
import { aPerformance } from '../../test/data';
import { problem, STAFF_PERFORMANCES_PATH, staffPerformancesHandler } from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import { server, settleRequests } from '../../test/server';

// 직원 화면: 입장할 회차 고르기(/staff, spec 7.14, R15). 직원인지는 저장한 staff로 정한다(spec 7.1).

const STAFF_ONLY = '직원만 쓸 수 있는 화면입니다.';

function page() {
  return within(screen.getByRole('main'));
}

function saveStaff() {
  saveAccessToken('token-1', '입장 직원', true);
}

describe('직원 화면: 회차 고르기', () => {
  it('R15: 제목 "입장 처리"와 "입장할 회차를 골라 주세요." 아래에 회차마다 "{제목} · {시각} · {장소}" 링크를 API 순서대로 두고, 누르면 그 회차의 입장 처리로 간다', async () => {
    saveStaff();
    server.use(
      staffPerformancesHandler([
        aPerformance({ id: 3, title: '한여름 밤의 꿈', venue: '혜화 소극장', startsAt: '2026-12-20T05:00:00Z' }),
        aPerformance({ id: 1, title: '작은 방의 햄릿', venue: '대학로 커튼홀', startsAt: '2026-12-20T10:30:00Z' }),
      ]),
    );
    const { router, user } = renderApp('/staff');

    const links = await page().findAllByRole('link', { name: / · / });
    expect(page().getByRole('heading', { level: 1, name: '입장 처리' })).toBeInTheDocument();
    expect(page().getByText('입장할 회차를 골라 주세요.')).toBeInTheDocument();
    expect(links.map((link) => link.textContent)).toEqual(['한여름 밤의 꿈 · 14:00 · 혜화 소극장', '작은 방의 햄릿 · 19:30 · 대학로 커튼홀']);
    expect(links[1]).toHaveAttribute('href', '/staff/performances/1');

    await user.click(links[1]);

    await waitFor(() => expect(router.state.location.pathname).toBe('/staff/performances/1'));
    expect(await page().findByRole('button', { name: '카메라 켜기' })).toBeInTheDocument();
  });

  it.each([
    ['19:30', 0, 1, '2026. 12. 20.(일) 19:30 · 대학로 커튼홀'],
    ['23:55', 1, 2, '2026. 12. 20.(일) 23:55 · 대학로 커튼홀'],
  ])(
    'R15: 같은 공연장·같은 날 두 회차(제목·장소가 같고 시각만 다름, #186)는 서로 다른 링크이고, %s 링크는 그 회차의 입장 처리로 가서 위쪽에 그 시각을 보인다',
    async (_, index, id, heading) => {
      saveStaff();
      server.use(
        staffPerformancesHandler([
          aPerformance({ id: 1, title: '작은 방의 햄릿', venue: '대학로 커튼홀', startsAt: '2026-12-20T10:30:00Z' }),
          aPerformance({ id: 2, title: '작은 방의 햄릿', venue: '대학로 커튼홀', startsAt: '2026-12-20T14:55:00Z' }),
        ]),
      );
      const { router, user } = renderApp('/staff');

      const links = await page().findAllByRole('link', { name: / · / });
      expect(links.map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
        ['작은 방의 햄릿 · 19:30 · 대학로 커튼홀', '/staff/performances/1'],
        ['작은 방의 햄릿 · 23:55 · 대학로 커튼홀', '/staff/performances/2'],
      ]);

      await user.click(links[index]);

      await waitFor(() => expect(router.state.location.pathname).toBe(`/staff/performances/${id}`));
      expect(await page().findByText(heading)).toBeInTheDocument();
      const other = heading.includes('19:30') ? '23:55' : '19:30';
      expect(page().queryByText(new RegExp(other))).not.toBeInTheDocument();
    },
  );

  it('R15: 회차가 없으면 "오늘 입장할 회차가 없습니다."(status)를 보여 준다', async () => {
    saveStaff();
    server.use(staffPerformancesHandler([]));
    renderApp('/staff');

    // 불러오는 중(status)이 먼저 보이므로 빈 목록 문구를 기다린 뒤 역할을 본다.
    expect(await page().findByText('오늘 입장할 회차가 없습니다.')).toHaveAttribute('role', 'status');
    expect(page().queryByText('입장 회차를 골라 주세요.')).not.toBeInTheDocument();
  });

  it('불러오는 동안 "불러오는 중입니다."를 보여 준다', async () => {
    saveStaff();
    server.use(staffPerformancesHandler([]));
    renderApp('/staff');

    expect(page().getByRole('status')).toHaveTextContent('불러오는 중입니다.');
    await waitFor(() => expect(page().getByRole('status')).toHaveTextContent('오늘 입장할 회차가 없습니다.'));
  });

  it.each([
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['응답 없음', () => HttpResponse.error(), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
  ])('%s면 7.6 문구를 보여 준다', async (_, respond, message) => {
    saveStaff();
    server.use(http.get(STAFF_PERFORMANCES_PATH, respond));
    renderApp('/staff');

    expect(await page().findByRole('alert')).toHaveTextContent(message);
  });

  it('R6: 직원이 아니면(저장한 staff가 없음) 요청 없이 제목 "입장 처리"와 "직원만 쓸 수 있는 화면입니다."만 보여 준다', async () => {
    saveAccessToken('token-1', '시연관객');
    // 핸들러가 없어 요청을 보내면 lifecycle이 실패로 만든다.
    renderApp('/staff');

    expect(page().getByRole('heading', { level: 1, name: '입장 처리' })).toBeInTheDocument();
    expect(page().getByRole('alert')).toHaveTextContent(STAFF_ONLY);
    await settleRequests();
  });

  it('R6: 직원으로 저장했어도 요청이 403 FORBIDDEN이면(다른 탭에서 계정을 바꿈) 같은 문구로 바꾼다', async () => {
    saveStaff();
    server.use(http.get(STAFF_PERFORMANCES_PATH, () => problem(403, 'FORBIDDEN')));
    renderApp('/staff');

    expect(await page().findByRole('alert')).toHaveTextContent(STAFF_ONLY);
    expect(page().getByRole('heading', { level: 1, name: '입장 처리' })).toBeInTheDocument();
  });

  it('R6: 로그인하지 않았으면 로그인 화면으로 보낸다', async () => {
    const { router } = renderApp('/staff');

    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
  });

  it('R6: 401 AUTH_REQUIRED(로그인 만료)면 토큰을 지우고 로그인 화면으로 보낸다(공통 처리)', async () => {
    saveStaff();
    server.use(http.get(STAFF_PERFORMANCES_PATH, () => problem(401, 'AUTH_REQUIRED')));
    const { router } = renderApp('/staff');

    expect(await screen.findByText('로그인이 필요합니다.')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');
    expect(getAccessToken()).toBeNull();
  });
});
