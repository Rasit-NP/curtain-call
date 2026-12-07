import { act, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { apiRequest } from '../api/client';
import { getAccessToken, getNickname, isStaff, saveAccessToken } from '../auth/tokenStorage';
import { worksHandler, problem, RESERVATIONS_PATH, reservationsHandler, staffPerformancesHandler } from '../test/handlers';
import { renderApp } from '../test/renderApp';
import { server } from '../test/server';

/** 공통 헤더(banner) */
function header() {
  return within(screen.getByRole('banner'));
}

async function login(user: ReturnType<typeof renderApp>['user']) {
  server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 })));
  // 라우터는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 이전 화면이 남아 있을 수 있다.
  await user.type(await screen.findByLabelText('아이디'), 'user1');
  await user.type(screen.getByLabelText('비밀번호'), 'password1');
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

describe('공통 헤더', () => {
  it('로그인 전에는 커튼콜(공연 목록)·내 예매·로그인 링크를 보여 주고 로그아웃은 없다', async () => {
    server.use(worksHandler([]));

    renderApp('/');

    expect(header().getByRole('link', { name: '커튼콜' })).toHaveAttribute('href', '/');
    expect(header().getByRole('link', { name: '내 예매' })).toHaveAttribute('href', '/reservations');
    expect(header().getByRole('link', { name: '로그인' })).toHaveAttribute('href', '/login');
    expect(header().queryByRole('button', { name: '로그아웃' })).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('로그인한 뒤에는 로그인 대신 로그아웃 버튼을 보여 준다', async () => {
    saveAccessToken('token-1');
    server.use(worksHandler([]));

    renderApp('/');

    expect(header().getByRole('link', { name: '커튼콜' })).toBeInTheDocument();
    expect(header().getByRole('link', { name: '내 예매' })).toBeInTheDocument();
    expect(header().getByRole('button', { name: '로그아웃' })).toBeInTheDocument();
    expect(header().queryByRole('link', { name: '로그인' })).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('로그인하면 헤더가 바로 로그아웃으로 바뀐다', async () => {
    server.use(worksHandler([]));
    const { user } = renderApp('/login');
    expect(header().getByRole('link', { name: '로그인' })).toBeInTheDocument();

    await login(user);

    expect(await header().findByRole('button', { name: '로그아웃' })).toBeInTheDocument();
    expect(header().queryByRole('link', { name: '로그인' })).not.toBeInTheDocument();
  });

  it('헤더의 로그인을 눌러 로그인하면 보던 화면(쿼리 포함)으로 돌아온다', async () => {
    server.use(worksHandler([]));
    const { router, user } = renderApp('/?sort=latest');

    await user.click(header().getByRole('link', { name: '로그인' }));
    expect(router.state.location.pathname).toBe('/login');

    await login(user);

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(router.state.location.search).toBe('?sort=latest');
  });

  it('로그인 화면에도 헤더가 있고, 로그인 링크는 지금 화면으로 표시되며 눌러도 돌아갈 화면을 잃지 않는다', async () => {
    server.use(reservationsHandler([]));
    const { router, user } = renderApp('/reservations');
    expect(await screen.findByLabelText('아이디')).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/login');

    const loginLink = header().getByRole('link', { name: '로그인' });
    expect(header().getByRole('link', { name: '커튼콜' })).toBeInTheDocument();
    expect(loginLink).toHaveAttribute('aria-current', 'page');

    await user.click(loginLink);
    expect(router.state.location.pathname).toBe('/login');
    await login(user);

    expect(await screen.findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });

  it('R6: 로그인 전에 헤더의 내 예매를 누르면 로그인 화면으로 가고, 로그인하면 내 예매 화면으로 온다', async () => {
    server.use(worksHandler([]), reservationsHandler([]));
    const { router, user } = renderApp('/');

    await user.click(header().getByRole('link', { name: '내 예매' }));
    expect(router.state.location.pathname).toBe('/login');

    await login(user);

    expect(await screen.findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
  });
});

describe('로그아웃', () => {
  it('로그아웃을 누르면 토큰을 지우고 공연 목록(/)으로 가며, 헤더가 로그인으로 바뀌고 안내 문구는 없다', async () => {
    saveAccessToken('token-1');
    server.use(reservationsHandler([]), worksHandler([]));
    const { router, user } = renderApp('/reservations');
    await screen.findByRole('heading', { level: 1, name: '내 예매' });

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    expect(getAccessToken()).toBeNull();
    expect(router.state.location.pathname).toBe('/');
    expect(header().getByRole('link', { name: '로그인' })).toBeInTheDocument();
    expect(header().queryByRole('button', { name: '로그아웃' })).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('공연 목록에서 로그아웃해도 그 화면에 머물며 헤더가 바로 로그인으로 바뀐다', async () => {
    saveAccessToken('token-1');
    server.use(worksHandler([]));
    const { router, user } = renderApp('/');
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    expect(getAccessToken()).toBeNull();
    expect(router.state.location.pathname).toBe('/');
    expect(header().getByRole('link', { name: '로그인' })).toBeInTheDocument();
  });
});

describe('401 AUTH_REQUIRED와 헤더', () => {
  it('R6: AUTH_REQUIRED로 토큰이 지워지면 헤더가 바로 로그인으로 바뀐다', async () => {
    saveAccessToken('expired-token');
    server.use(http.get(RESERVATIONS_PATH, () => problem(401, 'AUTH_REQUIRED')));

    const { router } = renderApp('/reservations');

    expect(await header().findByRole('link', { name: '로그인' })).toBeInTheDocument();
    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(header().queryByRole('button', { name: '로그아웃' })).not.toBeInTheDocument();
  });

  it('R6: 로그인 화면에 있어 화면 이동이 없어도, AUTH_REQUIRED로 토큰이 지워지면 헤더가 바로 로그인으로 바뀐다', async () => {
    saveAccessToken('expired-token');
    server.use(http.get(RESERVATIONS_PATH, () => problem(401, 'AUTH_REQUIRED')));
    const { router } = renderApp('/login');
    expect(header().getByRole('button', { name: '로그아웃' })).toBeInTheDocument();

    await act(async () => {
      await apiRequest(RESERVATIONS_PATH, { auth: true }).catch(() => {});
    });

    expect(getAccessToken()).toBeNull();
    expect(router.state.location.pathname).toBe('/login');
    expect(header().getByRole('link', { name: '로그인' })).toBeInTheDocument();
  });
});

describe('공통 헤더: 회원가입 링크와 닉네임(Issue #87)', () => {
  it('로그인 전에는 로그인 옆에 회원가입 링크(/signup)를 보여 준다', async () => {
    server.use(worksHandler([]));

    renderApp('/');

    const signupLink = header().getByRole('link', { name: '회원가입' });
    expect(signupLink).toHaveAttribute('href', '/signup');
    const loginLink = header().getByRole('link', { name: '로그인' });
    // '로그인' 바로 다음이 '회원가입'이다.
    expect(loginLink.compareDocumentPosition(signupLink) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('로그인한 뒤 저장된 닉네임이 있으면 로그아웃 옆에 "OO님"을 보여 주고, 로그인·회원가입 링크는 없다', async () => {
    saveAccessToken('token-1', '시연관객');
    server.use(worksHandler([]));

    renderApp('/');

    // 좁은 화면에서 닉네임만 줄이고 '님'은 남기려고 둘을 따로 감싼다. 그래서 글자는 '님'까지 이은 전체(마우스 올림 글과 같다)로 본다.
    const nickname = header().getByTitle('시연관객님');
    expect(nickname).toHaveTextContent(/^시연관객님$/);
    const logout = header().getByRole('button', { name: '로그아웃' });
    expect(nickname.compareDocumentPosition(logout) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(header().queryByRole('link', { name: '로그인' })).not.toBeInTheDocument();
    expect(header().queryByRole('link', { name: '회원가입' })).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('저장된 닉네임이 없으면(이 기능을 배포하기 전에 로그인함) "OO님" 없이 로그아웃만 보여 준다', async () => {
    saveAccessToken('token-1');
    server.use(worksHandler([]));

    renderApp('/');

    expect(header().getByRole('button', { name: '로그아웃' })).toBeInTheDocument();
    expect(screen.getByRole('banner')).not.toHaveTextContent('님');
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('로그인하면 응답의 닉네임을 저장하고 헤더에 바로 "OO님"을 보여 준다', async () => {
    server.use(
      worksHandler([]),
      http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: 'E2E관객1' })),
    );
    const { user } = renderApp('/login');

    await user.type(screen.getByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    expect(await header().findByTitle('E2E관객1님')).toHaveTextContent(/^E2E관객1님$/);
    expect(getNickname()).toBe('E2E관객1');
  });

  it('로그아웃하면 닉네임도 지우고 "OO님"이 사라진다', async () => {
    saveAccessToken('token-1', '시연관객');
    server.use(worksHandler([]));
    const { user } = renderApp('/');
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    expect(getNickname()).toBeNull();
    expect(screen.getByRole('banner')).not.toHaveTextContent('님');
  });

  it('R6: AUTH_REQUIRED를 받으면 닉네임도 지우고 "OO님"이 사라진다', async () => {
    saveAccessToken('expired-token', '시연관객');
    server.use(http.get(RESERVATIONS_PATH, () => problem(401, 'AUTH_REQUIRED')));

    const { router } = renderApp('/reservations');

    expect(await header().findByRole('link', { name: '로그인' })).toBeInTheDocument();
    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/login'));
    expect(getNickname()).toBeNull();
    expect(screen.getByRole('banner')).not.toHaveTextContent('님');
  });

  it('긴 닉네임도 전체 글자가 화면 읽기 프로그램에 읽히고, 마우스를 올리면 전체가 보인다', async () => {
    saveAccessToken('token-1', '커튼콜을사랑하는관객');
    server.use(worksHandler([]));

    renderApp('/');

    // 좁은 화면의 말줄임('…')은 CSS로만 하므로 글자는 그대로 남는다. 줄어든 모양은 360px E2E가 본다.
    expect(header().getByTitle('커튼콜을사랑하는관객님')).toHaveTextContent(/^커튼콜을사랑하는관객님$/);
    expect(screen.getByRole('banner')).toHaveTextContent('커튼콜을사랑하는관객님');
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('회원가입 화면에서는 헤더의 회원가입 링크가 지금 화면으로 표시된다', () => {
    renderApp('/signup');

    expect(header().getByRole('link', { name: '회원가입' })).toHaveAttribute('aria-current', 'page');
    expect(header().getByRole('link', { name: '로그인' })).not.toHaveAttribute('aria-current');
  });
});

describe('공통 헤더의 직원 메뉴(spec 7.8)', () => {
  it('R6: 직원이면 내 예매 대신 입장 처리(/staff) 링크를 보여 주고, 나머지(닉네임·로그아웃)는 같다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(worksHandler([]));

    renderApp('/');

    expect(header().getByRole('link', { name: '입장 처리' })).toHaveAttribute('href', '/staff');
    expect(header().queryByRole('link', { name: '내 예매' })).not.toBeInTheDocument();
    expect(header().getByTitle('입장 직원님')).toBeInTheDocument();
    expect(header().getByRole('button', { name: '로그아웃' })).toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('직원이 아니면 입장 처리 링크가 없다', async () => {
    saveAccessToken('token-1', '시연관객');
    server.use(worksHandler([]));

    renderApp('/');

    expect(header().getByRole('link', { name: '내 예매' })).toBeInTheDocument();
    expect(header().queryByRole('link', { name: '입장 처리' })).not.toBeInTheDocument();
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('직원 화면에서는 입장 처리 링크가 지금 화면으로 표시된다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(staffPerformancesHandler([]));

    renderApp('/staff');

    expect(header().getByRole('link', { name: '입장 처리' })).toHaveAttribute('aria-current', 'page');
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('오늘 입장할 회차가 없습니다.'));
  });

  it('R6: 직원이 로그아웃하면 직원 표시도 지우고 헤더가 바로 내 예매·로그인으로 바뀐다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(worksHandler([]));
    const { user } = renderApp('/');

    await user.click(header().getByRole('button', { name: '로그아웃' }));

    expect(header().getByRole('link', { name: '내 예매' })).toBeInTheDocument();
    expect(header().queryByRole('link', { name: '입장 처리' })).not.toBeInTheDocument();
    expect(isStaff()).toBe(false);
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));
  });

  it('R6: 직원이 AUTH_REQUIRED(로그인 만료)를 받으면 직원 표시도 지우고 헤더가 바로 내 예매로 바뀐다', async () => {
    saveAccessToken('token-1', '입장 직원', true);
    server.use(worksHandler([]), http.get('/api/reservations', () => problem(401, 'AUTH_REQUIRED')));
    renderApp('/');
    await waitFor(() => expect(screen.getByRole('status')).toHaveTextContent('예정된 공연이 없습니다.'));

    await act(async () => {
      await apiRequest('/api/reservations', { auth: true }).catch(() => undefined);
    });

    expect(header().getByRole('link', { name: '내 예매' })).toBeInTheDocument();
    expect(header().queryByRole('link', { name: '입장 처리' })).not.toBeInTheDocument();
    expect(isStaff()).toBe(false);
    expect(getAccessToken()).toBeNull();
  });
});
