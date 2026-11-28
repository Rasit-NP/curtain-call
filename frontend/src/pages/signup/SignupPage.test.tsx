import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { getAccessToken, getNickname, saveAccessToken } from '../../auth/tokenStorage';
import { performancesHandler, problem, RESERVATIONS_PATH } from '../../test/handlers';
import { PROTECTED_TEST_PATH, renderApp } from '../../test/renderApp';
import { server } from '../../test/server';

// 회원가입 화면(/signup, spec 6.11·7.10, Issue #87). 문구·검사 시점·중복 오류 위치는 Issue '이미 정한 정책'(사람, 2026-11-29)이다.

const SIGNUP_API = '/api/auth/signup';
const USERNAME_HINT = '영문 소문자로 시작, 영문 소문자·숫자·-·_ 4~20자';
const PASSWORD_HINT = '영문·숫자·특수문자 8~64자(공백 제외)';
const NICKNAME_HINT = '한글·영문·숫자 2~10자';

type User = ReturnType<typeof renderApp>['user'];

interface FormValues {
  username: string;
  password: string;
  passwordConfirm: string;
  nickname: string;
}

const VALID: FormValues = {
  username: 'curtain_fan',
  password: 'pass-word1!',
  passwordConfirm: 'pass-word1!',
  nickname: '커튼콜관객',
};

function signedUp(nickname = VALID.nickname) {
  return HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname }, { status: 201 });
}

function respondWith(resolver: Parameters<typeof http.post>[1]) {
  server.use(http.post(SIGNUP_API, resolver));
}

/** 회원가입 화면 영역. 헤더에도 '회원가입'·'로그인' 링크가 있어 화면 안으로 좁힌다. */
function signupScreen() {
  return within(screen.getByRole('region', { name: '회원가입' }));
}

const usernameInput = () => screen.getByLabelText('아이디');
const passwordInput = () => screen.getByLabelText('비밀번호');
const confirmInput = () => screen.getByLabelText('비밀번호 확인');
const nicknameInput = () => screen.getByLabelText('닉네임');

/** 칸을 채운다. 빈 문자열인 칸은 건드리지 않는다. */
async function fillForm(user: User, overrides: Partial<FormValues> = {}) {
  const values = { ...VALID, ...overrides };
  if (values.username) await user.type(usernameInput(), values.username);
  if (values.password) await user.type(passwordInput(), values.password);
  if (values.passwordConfirm) await user.type(confirmInput(), values.passwordConfirm);
  if (values.nickname) await user.type(nicknameInput(), values.nickname);
}

async function submit(user: User) {
  await user.click(screen.getByRole('button', { name: '가입하기' }));
}

describe('회원가입 화면', () => {
  it('제목, 칸 네 개(아이디·비밀번호·비밀번호 확인·닉네임), 가입하기 버튼이 있고, 칸 아래 규칙 안내가 보이며 처음에는 문구가 없다', () => {
    renderApp('/signup');

    expect(screen.getByRole('heading', { level: 1, name: '회원가입' })).toBeInTheDocument();
    expect(usernameInput()).toHaveAttribute('type', 'text');
    expect(passwordInput()).toHaveAttribute('type', 'password');
    expect(confirmInput()).toHaveAttribute('type', 'password');
    expect(nicknameInput()).toHaveAttribute('type', 'text');
    expect(usernameInput()).toHaveAccessibleDescription(USERNAME_HINT);
    expect(passwordInput()).toHaveAccessibleDescription(PASSWORD_HINT);
    expect(confirmInput()).toHaveAccessibleDescription('');
    expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
    for (const hint of [USERNAME_HINT, PASSWORD_HINT, NICKNAME_HINT]) {
      expect(signupScreen().getByText(hint)).toBeVisible();
    }
    for (const input of [usernameInput(), passwordInput(), confirmInput(), nicknameInput()]) {
      expect(input).not.toHaveAttribute('aria-invalid');
    }
    expect(screen.getByRole('button', { name: '가입하기' })).toBeEnabled();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('가입하기 아래에 "이미 계정이 있으신가요? 로그인" 링크(/login)가 있다', () => {
    renderApp('/signup');

    expect(signupScreen().getByText(/이미 계정이 있으신가요\?/)).toBeInTheDocument();
    expect(signupScreen().getByRole('link', { name: '로그인' })).toHaveAttribute('href', '/login');
  });

  it('약관 동의 체크, 비밀번호 보기 버튼은 만들지 않는다(가입하기 말고 다른 버튼·체크가 없다)', () => {
    renderApp('/signup');

    expect(signupScreen().queryByRole('checkbox')).not.toBeInTheDocument();
    expect(signupScreen().getAllByRole('button').map((button) => button.textContent)).toEqual(['가입하기']);
  });

  it('아이디 칸은 휴대폰 자판이 첫 글자를 대문자로 바꾸지 않게 한다', () => {
    renderApp('/signup');

    expect(usernameInput()).toHaveAttribute('autocapitalize', 'none');
  });

  it('로그인한 상태로 오면 공연 목록(/)으로 보낸다', async () => {
    saveAccessToken('token-1', '시연관객');
    server.use(performancesHandler([]));

    const { router } = renderApp('/signup');

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(await screen.findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
  });
});

describe('회원가입 화면: 칸 검사 시점', () => {
  it('입력하는 동안에는 문구를 보여 주지 않고, 칸을 떠날 때 그 칸만 검사해 문구를 보여 준다', async () => {
    const { user } = renderApp('/signup');

    await user.type(usernameInput(), 'Curtain');
    expect(usernameInput()).not.toHaveAttribute('aria-invalid');

    await user.tab();

    expect(usernameInput()).toHaveAttribute('aria-invalid', 'true');
    expect(usernameInput()).toHaveAccessibleDescription(`${USERNAME_HINT} 아이디에는 대문자를 쓸 수 없습니다.`);
    // 아직 떠나지 않은 칸(커서가 옮겨 간 비밀번호 포함)은 비어 있어도 검사하지 않는다.
    expect(passwordInput()).toHaveFocus();
    for (const input of [passwordInput(), confirmInput(), nicknameInput()]) {
      expect(input).not.toHaveAttribute('aria-invalid');
    }
  });

  it('빈 칸을 지나가기만 해도 떠날 때 입력해 달라는 문구를 보여 준다', async () => {
    const { user } = renderApp('/signup');

    await user.click(usernameInput());
    await user.tab();

    expect(usernameInput()).toHaveAccessibleDescription(`${USERNAME_HINT} 아이디를 입력해 주세요.`);
  });

  it('규칙에 맞지 않으면 따로 문구를 더하지 않고 안내 글자가 오류로 바뀐다', async () => {
    const { user } = renderApp('/signup');

    await user.type(usernameInput(), '1abc');
    await user.tab();

    expect(usernameInput()).toHaveAttribute('aria-invalid', 'true');
    expect(usernameInput()).toHaveAccessibleDescription(USERNAME_HINT);
    expect(signupScreen().getAllByText(USERNAME_HINT)).toHaveLength(1);
  });

  it('문구가 뜬 칸은 고치는 동안 바로 다시 검사해 문구가 바뀌고, 맞으면 칸을 떠나지 않아도 문구가 사라진다', async () => {
    const { user } = renderApp('/signup');
    await user.type(usernameInput(), 'Curtain');
    await user.tab();

    await user.clear(usernameInput());
    await user.type(usernameInput(), 'c');
    expect(usernameInput()).toHaveAttribute('aria-invalid', 'true');
    expect(usernameInput()).toHaveAccessibleDescription(USERNAME_HINT);

    await user.type(usernameInput(), 'urtain');

    expect(usernameInput()).toHaveFocus();
    expect(usernameInput()).not.toHaveAttribute('aria-invalid');
    expect(usernameInput()).toHaveAccessibleDescription(USERNAME_HINT);
  });

  it('맞게 고쳐 문구가 사라진 뒤에는 다시 칸을 떠날 때까지 문구를 보여 주지 않는다', async () => {
    const { user } = renderApp('/signup');
    await user.type(usernameInput(), 'Curtain');
    await user.tab();
    await user.clear(usernameInput());
    await user.type(usernameInput(), 'curtain');

    await user.type(usernameInput(), '!');
    expect(usernameInput()).not.toHaveAttribute('aria-invalid');

    await user.tab();
    expect(usernameInput()).toHaveAttribute('aria-invalid', 'true');
  });

  it('가입하기를 누르면 모든 칸을 검사해 문구를 보여 주고, 첫 번째로 틀린 칸으로 커서를 옮기며 요청하지 않는다', async () => {
    let calls = 0;
    respondWith(() => {
      calls += 1;
      return signedUp();
    });
    const { user } = renderApp('/signup');
    await fillForm(user, { password: '', passwordConfirm: '', nickname: 'ㅋ' });

    await submit(user);

    expect(passwordInput()).toHaveFocus();
    expect(usernameInput()).not.toHaveAttribute('aria-invalid');
    expect(passwordInput()).toHaveAccessibleDescription(`${PASSWORD_HINT} 비밀번호를 입력해 주세요.`);
    expect(confirmInput()).toHaveAccessibleDescription('비밀번호 확인을 입력해 주세요.');
    expect(nicknameInput()).toHaveAttribute('aria-invalid', 'true');
    expect(nicknameInput()).toHaveAccessibleDescription(NICKNAME_HINT);
    expect(calls).toBe(0);
  });

  it('비밀번호에 한글이 들어 있으면 한/영 전환 문구를, 아이디와 같으면 다른 비밀번호를 넣으라는 문구를 보여 준다', async () => {
    const { user } = renderApp('/signup');
    await user.type(usernameInput(), 'curtainfan');
    await user.type(passwordInput(), 'ㅔㅁㄴㄴ1234');
    await user.tab();
    expect(passwordInput()).toHaveAccessibleDescription(
      `${PASSWORD_HINT} 비밀번호에 한글이 들어 있습니다. 한/영 전환을 확인해 주세요.`,
    );

    await user.clear(passwordInput());
    await user.type(passwordInput(), 'curtainfan');
    await user.tab();

    expect(passwordInput()).toHaveAccessibleDescription(`${PASSWORD_HINT} 아이디와 다른 비밀번호를 입력해 주세요.`);
  });

  it('비밀번호가 아이디와 같다는 문구가 뜬 뒤 아이디를 고치면 비밀번호 칸도 바로 다시 검사해 문구가 사라진다', async () => {
    const { user } = renderApp('/signup');
    await user.type(usernameInput(), 'curtainfan');
    await user.type(passwordInput(), 'curtainfan');
    await user.tab();
    expect(passwordInput()).toHaveAttribute('aria-invalid', 'true');

    await user.type(usernameInput(), 'x');

    expect(passwordInput()).not.toHaveAttribute('aria-invalid');
  });

  it('비밀번호 확인이 다르면 일치하지 않는다는 문구를 보여 주고, 비밀번호를 같게 고치면 사라진다', async () => {
    const { user } = renderApp('/signup');
    await user.type(passwordInput(), 'pass-word1!');
    await user.type(confirmInput(), 'pass-word1?');
    await user.tab();
    expect(confirmInput()).toHaveAccessibleDescription('비밀번호가 일치하지 않습니다.');

    await user.clear(passwordInput());
    await user.type(passwordInput(), 'pass-word1?');

    expect(confirmInput()).not.toHaveAttribute('aria-invalid');
  });
});

describe('회원가입 화면: 가입 요청', () => {
  it('맞게 입력하고 가입하면 아이디·비밀번호·닉네임만 보내고(비밀번호 확인은 보내지 않는다), 토큰과 닉네임을 저장해 돌아갈 화면이 없으면 공연 목록(/)으로 간다', async () => {
    let received: unknown;
    respondWith(async ({ request }) => {
      received = await request.json();
      return signedUp();
    });
    server.use(performancesHandler([]));
    const { router, user } = renderApp('/signup');
    await fillForm(user);

    await submit(user);

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(received).toEqual({ username: 'curtain_fan', password: 'pass-word1!', nickname: '커튼콜관객' });
    expect(getAccessToken()).toBe('token-1');
    expect(getNickname()).toBe('커튼콜관객');
    expect(await screen.findByRole('heading', { level: 1, name: '공연 목록' })).toBeInTheDocument();
    const header = within(screen.getByRole('banner'));
    expect(header.getByTitle('커튼콜관객님')).toBeInTheDocument();
    expect(header.getByRole('button', { name: '로그아웃' })).toBeInTheDocument();
  });

  it('R6: 돌아갈 화면이 있으면 가입한 뒤 그 화면(쿼리 포함)으로 간다', async () => {
    respondWith(() => signedUp());
    const { user } = renderApp({ pathname: '/signup', state: { from: `${PROTECTED_TEST_PATH}?page=2` } });
    await fillForm(user);

    await submit(user);

    expect(await screen.findByText(`경로: ${PROTECTED_TEST_PATH}?page=2`)).toBeInTheDocument();
  });

  it('돌아갈 경로가 앱 안의 경로가 아니면 공연 목록(/)으로 간다', async () => {
    respondWith(() => signedUp());
    server.use(performancesHandler([]));
    const { router, user } = renderApp({ pathname: '/signup', state: { from: '//evil.example/steal' } });
    await fillForm(user);

    await submit(user);

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
  });

  it('R8: 409 USERNAME_TAKEN이면 아이디 칸 아래에 문구를 보여 주고 커서를 아이디 칸으로 옮긴다. 다른 칸을 고치거나 칸을 떠나도 남고, 아이디를 고치면 사라진다', async () => {
    respondWith(() => problem(409, 'USERNAME_TAKEN'));
    const { router, user } = renderApp('/signup');
    await fillForm(user);

    await submit(user);

    await waitFor(() => expect(usernameInput()).toHaveAttribute('aria-invalid', 'true'));
    expect(usernameInput()).toHaveAccessibleDescription(`${USERNAME_HINT} 이미 사용 중인 아이디입니다.`);
    expect(usernameInput()).toHaveFocus();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(router.state.location.pathname).toBe('/signup');
    expect(getAccessToken()).toBeNull();

    await user.tab();
    await user.type(nicknameInput(), '님');
    expect(usernameInput()).toHaveAccessibleDescription(`${USERNAME_HINT} 이미 사용 중인 아이디입니다.`);

    await user.type(usernameInput(), '2');
    expect(usernameInput()).not.toHaveAttribute('aria-invalid');
    expect(usernameInput()).toHaveAccessibleDescription(USERNAME_HINT);
  });

  it('R8: 409 NICKNAME_TAKEN이면 닉네임 칸 아래에 문구를 보여 주고 커서를 닉네임 칸으로 옮기며, 닉네임을 고치면 사라진다', async () => {
    respondWith(() => problem(409, 'NICKNAME_TAKEN'));
    const { user } = renderApp('/signup');
    await fillForm(user);

    await submit(user);

    await waitFor(() => expect(nicknameInput()).toHaveAttribute('aria-invalid', 'true'));
    expect(nicknameInput()).toHaveAccessibleDescription(`${NICKNAME_HINT} 이미 사용 중인 닉네임입니다.`);
    expect(nicknameInput()).toHaveFocus();
    expect(usernameInput()).not.toHaveAttribute('aria-invalid');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    await user.type(nicknameInput(), '2');
    expect(nicknameInput()).not.toHaveAttribute('aria-invalid');
  });

  it.each([
    ['400 INVALID_INPUT', () => problem(400, 'INVALID_INPUT'), '입력한 내용을 확인해 주세요.'],
    ['500 INTERNAL_ERROR', () => problem(500, 'INTERNAL_ERROR'), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['code가 없는 500', () => new HttpResponse(null, { status: 500 }), '일시적인 오류가 발생했습니다. 잠시 후 다시 시도해 주세요.'],
    ['code가 없는 502(결정 0133)', () => new HttpResponse(null, { status: 502 }), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
    ['네트워크 오류(응답 없음)', () => HttpResponse.error(), '서버에 연결할 수 없습니다. 잠시 후 다시 시도해 주세요.'],
  ])('%s면 가입하기 버튼 위 한 곳에 안내 문구를 보여 주고 화면에 머문다', async (_, response, message) => {
    respondWith(response);
    const { router, user } = renderApp('/signup');
    await fillForm(user);

    await submit(user);

    const alert = await signupScreen().findByRole('alert');
    expect(alert).toHaveTextContent(message);
    const button = screen.getByRole('button', { name: '가입하기' });
    expect(alert.compareDocumentPosition(button) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    for (const input of [usernameInput(), passwordInput(), confirmInput(), nicknameInput()]) {
      expect(input).not.toHaveAttribute('aria-invalid');
    }
    expect(router.state.location.pathname).toBe('/signup');
    expect(getAccessToken()).toBeNull();
    expect(button).toBeEnabled();
  });

  it('가입 요청 중에는 가입하기 버튼을 누를 수 없고, 버튼이나 Enter로 다시 제출해도 요청은 한 번이다', async () => {
    let release: (() => void) | undefined;
    let calls = 0;
    respondWith(() => {
      calls += 1;
      return new Promise<Response>((resolve) => {
        release = () => resolve(signedUp());
      });
    });
    server.use(performancesHandler([]));
    const { router, user } = renderApp('/signup');
    await fillForm(user);

    await submit(user);
    await vi.waitFor(() => expect(release).toBeDefined());
    expect(screen.getByRole('button', { name: '가입하기' })).toBeDisabled();
    await submit(user);
    await user.type(nicknameInput(), '{Enter}');

    release?.();
    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(calls).toBe(1);
  });

  it('가입하기 버튼이 막히기 전에 들어온 두 번째 제출(폼 제출)도 요청하지 않는다', async () => {
    let release: (() => void) | undefined;
    let calls = 0;
    respondWith(() => {
      calls += 1;
      return new Promise<Response>((resolve) => {
        release = () => resolve(signedUp());
      });
    });
    server.use(performancesHandler([]));
    const { router, user } = renderApp('/signup');
    await fillForm(user);
    await submit(user);
    await vi.waitFor(() => expect(release).toBeDefined());

    // 막힌 버튼을 거치지 않는 제출(버튼이 막히기 전의 Enter 등)을 폼 제출 이벤트로 흉내 낸다.
    fireEvent.submit(nicknameInput().closest('form')!);

    release?.();
    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(calls).toBe(1);
  });

  it('다시 가입하기를 누르면 이전 안내 문구를 지운다', async () => {
    let release: (() => void) | undefined;
    let calls = 0;
    respondWith(() => {
      calls += 1;
      if (calls === 1) return problem(500, 'INTERNAL_ERROR');
      return new Promise<Response>((resolve) => {
        release = () => resolve(signedUp());
      });
    });
    server.use(performancesHandler([]));
    const { router, user } = renderApp('/signup');
    await fillForm(user);
    await submit(user);
    await signupScreen().findByRole('alert');

    await submit(user);

    await vi.waitFor(() => expect(release).toBeDefined());
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    release?.();
    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
  });
});

describe('회원가입 화면: 요청 중에 떠나기', () => {
  it('가입 요청 중에 화면을 떠났는데 나중에 성공 응답이 오면 토큰과 닉네임은 저장하고 화면은 옮기지 않는다(결정 0132)', async () => {
    server.use(performancesHandler([]));
    let open!: () => void;
    const opened = new Promise<void>((resolve) => (open = resolve));
    respondWith(async () => {
      await opened;
      return signedUp();
    });
    const { router, user } = renderApp({ pathname: '/signup', state: { from: RESERVATIONS_PATH } });
    await fillForm(user);
    await submit(user);

    const header = within(screen.getByRole('banner'));
    await user.click(header.getByRole('link', { name: '커튼콜' }));
    await screen.findByRole('heading', { level: 1, name: '공연 목록' });
    open();

    expect(await header.findByTitle('커튼콜관객님')).toBeInTheDocument();
    expect(getAccessToken()).toBe('token-1');
    expect(getNickname()).toBe('커튼콜관객');
    expect(router.state.location.pathname).toBe('/');
  });
});

describe('로그인 화면과 회원가입 화면 오가기', () => {
  it('R6: 가드가 보낸 로그인 화면에서 회원가입 링크로 가서 가입하면 원래 화면(쿼리 포함)으로 돌아온다', async () => {
    respondWith(() => signedUp());
    const { router, user } = renderApp(`${PROTECTED_TEST_PATH}?page=2`);
    expect(router.state.location.pathname).toBe('/login');

    await user.click(within(screen.getByRole('region', { name: '로그인' })).getByRole('link', { name: '회원가입' }));
    expect(router.state.location.pathname).toBe('/signup');
    await fillForm(user);
    await submit(user);

    expect(await screen.findByText(`경로: ${PROTECTED_TEST_PATH}?page=2`)).toBeInTheDocument();
  });

  it('R6: 로그인 → 회원가입 → 로그인 링크로 돌아와 로그인해도 원래 화면으로 돌아온다', async () => {
    server.use(http.post('/api/auth/login', () => HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '시연관객' })));
    const { router, user } = renderApp(`${PROTECTED_TEST_PATH}?page=2`);

    await user.click(within(screen.getByRole('region', { name: '로그인' })).getByRole('link', { name: '회원가입' }));
    await user.click(signupScreen().getByRole('link', { name: '로그인' }));
    expect(router.state.location.pathname).toBe('/login');
    await user.type(screen.getByLabelText('아이디'), 'user1');
    await user.type(screen.getByLabelText('비밀번호'), 'password1');
    await user.click(screen.getByRole('button', { name: '로그인' }));

    expect(await screen.findByText(`경로: ${PROTECTED_TEST_PATH}?page=2`)).toBeInTheDocument();
  });

  it('R6: 헤더의 회원가입·로그인 링크로 오가도 돌아갈 화면을 잃지 않는다', async () => {
    respondWith(() => signedUp());
    const { router, user } = renderApp(`${PROTECTED_TEST_PATH}?page=2`);
    const header = within(screen.getByRole('banner'));

    await user.click(header.getByRole('link', { name: '회원가입' }));
    expect(router.state.location.pathname).toBe('/signup');
    await user.click(header.getByRole('link', { name: '로그인' }));
    expect(router.state.location.pathname).toBe('/login');
    await user.click(header.getByRole('link', { name: '회원가입' }));
    // 지금 화면인 회원가입 링크를 다시 눌러도 잃지 않는다.
    await user.click(header.getByRole('link', { name: '회원가입' }));
    await fillForm(user);
    await submit(user);

    expect(await screen.findByText(`경로: ${PROTECTED_TEST_PATH}?page=2`)).toBeInTheDocument();
  });

  it('헤더의 회원가입으로 가입하면 보던 화면(쿼리 포함)으로 돌아온다', async () => {
    respondWith(() => signedUp());
    server.use(performancesHandler([]));
    const { router, user } = renderApp('/?sort=latest');

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: '회원가입' }));
    await fillForm(user);
    await submit(user);

    await vi.waitFor(() => expect(router.state.location.pathname).toBe('/'));
    expect(router.state.location.search).toBe('?sort=latest');
  });

  it('R6: AUTH_REQUIRED로 온 로그인 화면의 "로그인이 필요합니다." 안내는 회원가입 화면으로 넘기지 않고, 돌아온 로그인 화면에도 다시 보이지 않는다', async () => {
    saveAccessToken('expired-token');
    server.use(http.get(RESERVATIONS_PATH, () => problem(401, 'AUTH_REQUIRED')));
    const { user } = renderApp(`${PROTECTED_TEST_PATH}?page=2`);
    await user.click(screen.getByRole('button', { name: '내 예매 불러오기' }));
    expect(await screen.findByRole('alert')).toHaveTextContent('로그인이 필요합니다.');

    await user.click(within(screen.getByRole('region', { name: '로그인' })).getByRole('link', { name: '회원가입' }));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    await user.click(signupScreen().getByRole('link', { name: '로그인' }));

    expect(await screen.findByRole('button', { name: '로그인' })).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });
});
