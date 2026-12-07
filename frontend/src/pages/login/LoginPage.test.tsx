import { act, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { REQUEST_TIMEOUT_MS } from '../../api/client';
import { guardRedirectState } from '../../auth/loginRedirect';
import { getAccessToken, getNickname, isStaff, saveAccessToken } from '../../auth/tokenStorage';
import { reservationsHandler, staffPerformancesHandler, worksHandler } from '../../test/handlers';
import { renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

const LOGIN_PATH = '/api/auth/login';

function problem(status: number, code: string) {
  return HttpResponse.json({ status, code }, { status, headers: { 'Content-Type': 'application/problem+json' } });
}

function respondWith(resolver: Parameters<typeof http.post>[1]) {
  server.use(http.post(LOGIN_PATH, resolver));
}

async function submitLogin(user: ReturnType<typeof renderApp>['user'], username = 'user1', password = 'password1') {
  await user.type(screen.getByLabelText('아이디'), username);
  await user.type(screen.getByLabelText('비밀번호'), password);
  await user.click(screen.getByRole('button', { name: '로그인' }));
}

describe('로그인 화면', () => {
  it('아이디·비밀번호 입력과 로그인 버튼이 있고, 처음에는 안내 문구가 없다', () => {
    renderApp('/login');

    expect(screen.getByLabelText('아이디')).toHaveAttribute('type', 'text');
    expect(screen.getByLabelText('비밀번호')).toHaveAttribute('type', 'password');
    expect(screen.getByRole('button', { name: '로그인' })).toBeEnabled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('로그인에 성공하면 입력한 아이디·비밀번호로 요청하고, 토큰을 저장한 뒤 돌아갈 화면이 없으면 공연 목록(/)으로 간다', async () => {
    let received: unknown;
    respondWith(async ({ request }) => {
      received = await request.json();
      return HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 });
    });
    // 로그인 뒤 가는 공연 목록 화면이 부르는 API
    server.use(worksHandler([]));
    const { router, user } = renderApp('/login');

    await submitLogin(user, 'user1', 'password1');

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(received).toEqual({ username: 'user1', password: 'password1' });
    expect(getAccessToken()).toBe('token-1');
    // 라우터는 화면 이동을 transition으로 그려, 위치가 바뀐 뒤에도 잠시 로그인 화면이 남아 있을 수 있다.
    expect(await screen.findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: '로그인' })).not.toBeInTheDocument();
  });

  it('R6: 로그인 실패(401 INVALID_CREDENTIALS)는 토큰을 지우거나 화면을 옮기지 않고 안내 문구만 보여 준다', async () => {
    saveAccessToken('kept-token');
    respondWith(() => problem(401, 'INVALID_CREDENTIALS'));
    const { router, user } = renderApp('/login');

    await submitLogin(user);

    expect(await screen.findByRole('alert')).toHaveTextContent('아이디 또는 비밀번호가 올바르지 않습니다.');
    expect(getAccessToken()).toBe('kept-token');
    expect(router.state.location.pathname).toBe('/login');
    expect(screen.getByRole('button', { name: '로그인' })).toBeEnabled();
  });

  it.each([
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), '입력한 내용을 확인해 주세요.'],
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['code가 없는 500', () => new HttpResponse(null, { status: 500 }), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['code가 없는 502(개발 서버 프록시, 결정 0133)', () => new HttpResponse(null, { status: 502 }), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
    ['네트워크 오류(응답 없음)', () => HttpResponse.error(), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
  ])('%s면 code별 안내 문구를 보여 주고 화면에 머문다', async (_, response, message) => {
    respondWith(response);
    const { router, user } = renderApp('/login');

    await submitLogin(user);

    expect(await screen.findByRole('alert')).toHaveTextContent(message);
    expect(router.state.location.pathname).toBe('/login');
    expect(getAccessToken()).toBeNull();
  });

  it('로그인 요청이 10초 동안 응답하지 않으면 서버에 연결할 수 없습니다 문구를 보여 준다', async () => {
    // React Testing Library는 user-event 조작 뒤 setTimeout(0)을 기다리는데, vitest의 가짜 타이머는 알아보지 못한다.
    // shouldAdvanceTime으로 가짜 시계가 실제 시간만큼은 흐르게 해 그 대기를 풀고, 10초는 advanceTimersByTimeAsync로 앞당긴다.
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    respondWith(() => new Promise<never>(() => {}));
    const { user } = renderApp('/login', { advanceTimers: (ms) => vi.advanceTimersByTime(ms) });

    await submitLogin(user);
    // shouldAdvanceTime 때문에 실제로 흐른 몇 ms만큼 가짜 시계가 더 갈 수 있어, 직전 확인은 여유를 둔다.
    await act(() => vi.advanceTimersByTimeAsync(REQUEST_TIMEOUT_MS - 500));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    await act(() => vi.advanceTimersByTimeAsync(500));

    // findBy로 기다리면 기다리는 동안 가짜 시계가 더 흘러 10초보다 늦은 시간 제한도 통과하므로, 바로 확인한다.
    expect(screen.getByRole('alert')).toHaveTextContent('서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.');
    expect(screen.getByRole('button', { name: '로그인' })).toBeEnabled();
  });

  it('로그인 요청 중에는 로그인 버튼을 누를 수 없고, 다시 누르면 이전 안내 문구를 지운다', async () => {
    let release: (() => void) | undefined;
    let calls = 0;
    respondWith(() => {
      calls += 1;
      if (calls === 1) return problem(401, 'INVALID_CREDENTIALS');
      return new Promise<Response>((resolve) => {
        release = () => resolve(HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 }));
      });
    });
    // 로그인 뒤 가는 공연 목록 화면이 부르는 API
    server.use(worksHandler([]));
    const { router, user } = renderApp('/login');
    await submitLogin(user);
    await screen.findByRole('alert');

    await user.click(screen.getByRole('button', { name: '로그인' }));

    await vi.waitFor(() => expect(release).toBeDefined());
    expect(screen.getByRole('button', { name: '로그인' })).toBeDisabled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    release?.();
    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(calls).toBe(2);
  });
});

describe('로그인 화면: 요청 중에 떠나기', () => {
  it('로그인 요청 중에 화면을 떠났는데 나중에 성공 응답이 오면 토큰은 저장하고 화면은 옮기지 않는다', async () => {
    server.use(worksHandler([]));
    let open!: () => void;
    const opened = new Promise<void>((resolve) => (open = resolve));
    server.use(
      http.post('/api/auth/login', async () => {
        await opened;
        return HttpResponse.json({ accessToken: 'late-token', expiresIn: 3600 });
      }),
    );
    // 가드가 보낸 로그인 화면이라 로그인하면 돌아갈 화면(/reservations)이 있다.
    const { router, user } = renderApp('/reservations');
    await user.type(await screen.findByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    const header = within(screen.getByRole('banner'));
    await user.click(header.getByRole('link', { name: '커튼콜' }));
    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    open();

    await waitFor(() => expect(getAccessToken()).toBe('late-token'));
    expect(await header.findByRole('button', { name: '로그아웃' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/');
  });
});

describe('로그인 화면: 회원가입 링크와 닉네임(Issue #87)', () => {
  it('로그인 버튼 아래에 "아직 회원이 아니신가요? 회원가입" 링크(/signup)가 있다', () => {
    renderApp('/login');

    const loginScreen = within(screen.getByRole('region', { name: '로그인' }));
    expect(loginScreen.getByText(/아직 회원이 아니신가요\?/)).toBeInTheDocument();
    expect(loginScreen.getByRole('link', { name: '회원가입' })).toHaveAttribute('href', '/signup');
  });

  it('로그인에 성공하면 응답의 닉네임도 토큰과 함께 저장한다', async () => {
    respondWith(() => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '시연관객' }));
    server.use(worksHandler([]));
    const { router, user } = renderApp('/login');

    await submitLogin(user);

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(getAccessToken()).toBe('token-1');
    expect(getNickname()).toBe('시연관객');
  });

  it('응답에 닉네임이 없으면 토큰만 저장하고 전에 저장된 닉네임은 지운다', async () => {
    saveAccessToken('old-token', '다른계정');
    respondWith(() => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 }));
    server.use(worksHandler([]));
    const { router, user } = renderApp('/login');

    await submitLogin(user);

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(getAccessToken()).toBe('token-1');
    expect(getNickname()).toBeNull();
  });

  it('로그인 요청 중에 화면을 떠났는데 나중에 성공 응답이 오면 닉네임도 저장해 헤더에 "OO님"이 보인다', async () => {
    server.use(worksHandler([]));
    let open!: () => void;
    const opened = new Promise<void>((resolve) => (open = resolve));
    respondWith(async () => {
      await opened;
      return HttpResponse.json({ accessToken: 'late-token', expiresIn: 3600, nickname: '시연관객' });
    });
    const { router, user } = renderApp('/login');
    await user.type(screen.getByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    const header = within(screen.getByRole('banner'));
    await user.click(header.getByRole('link', { name: '커튼콜' }));
    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    open();

    expect(await header.findByTitle('시연관객님')).toBeInTheDocument();
    expect(getNickname()).toBe('시연관객');
    expect(router.state.location.pathname).toBe('/');
  });
});

describe('직원 로그인(spec 7.1, R6·R15)', () => {
  it('R6: 직원(staff true)이 로그인하면 직원인지를 저장하고, 돌아갈 화면이 있어도 직원 화면(/staff)으로 간다', async () => {
    respondWith(() => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '입장 직원', staff: true }));
    server.use(staffPerformancesHandler([]));
    // 내 예매(로그인 필요)에서 가드가 로그인 화면으로 보냈다(돌아갈 화면이 있음).
    const { router, user } = renderApp('/reservations');
    await screen.findByLabelText('아이디');

    await submitLogin(user, 'staff.demo', 'password1');

    expect(await screen.findByRole('heading', { level: 1, name: '입장 처리' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/staff');
    expect(isStaff()).toBe(true);
    expect(getNickname()).toBe('입장 직원');
  });

  it.each([
    ['staff false', { staff: false }],
    ['staff 없음(이 기능 전의 응답)', {}],
  ])('R6: 직원이 아니면(%s) 직원인지를 저장하지 않고 돌아갈 화면으로 간다', async (_, extra) => {
    saveAccessToken('old-token', '입장 직원', true);
    respondWith(() => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '시연관객', ...extra }));
    server.use(reservationsHandler([]));
    // 예전 직원 값이 남은 채 로그인 화면을 연다(가드가 /reservations에서 보낸 것처럼 돌아갈 화면을 담는다).
    const { router, user } = renderApp({
      pathname: '/login',
      state: guardRedirectState({ pathname: '/reservations', search: '', hash: '', state: null }),
    });
    await screen.findByLabelText('아이디');

    await submitLogin(user);

    expect(await screen.findByRole('heading', { level: 1, name: '내 예매' })).toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/reservations');
    expect(isStaff()).toBe(false);
  });
});
