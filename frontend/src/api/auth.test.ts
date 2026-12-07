import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { saveAccessToken } from '../auth/tokenStorage';
import { server } from '../test/server';
import { login, signup } from './auth';

describe('로그인 API', () => {
  it('아이디와 비밀번호를 POST /api/auth/login으로 보내고 토큰 응답을 돌려준다', async () => {
    let received: unknown;
    server.use(
      http.post('/api/auth/login', async ({ request }) => {
        received = await request.json();
        return HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 });
      }),
    );

    await expect(login({ username: 'user1', password: 'password1' })).resolves.toEqual({
      accessToken: 'token-1',
      expiresIn: 3600,
    });
    expect(received).toEqual({ username: 'user1', password: 'password1' });
  });

  it('R6: 로그인 요청에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다', async () => {
    saveAccessToken('stale-token');
    let authorization: string | null = 'not-called';
    server.use(
      http.post('/api/auth/login', ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600 });
      }),
    );

    await login({ username: 'user1', password: 'password1' });

    expect(authorization).toBeNull();
  });
});

describe('회원가입 API', () => {
  it('아이디·비밀번호·닉네임을 POST /api/auth/signup으로 보내고 201의 토큰·닉네임 응답을 돌려준다', async () => {
    let received: unknown;
    server.use(
      http.post('/api/auth/signup', async ({ request }) => {
        received = await request.json();
        return HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '커튼콜관객' }, { status: 201 });
      }),
    );

    await expect(signup({ username: 'curtain_fan', password: 'pass-word1!', nickname: '커튼콜관객' })).resolves.toEqual({
      accessToken: 'token-1',
      expiresIn: 3600,
      nickname: '커튼콜관객',
    });
    expect(received).toEqual({ username: 'curtain_fan', password: 'pass-word1!', nickname: '커튼콜관객' });
  });

  it('R6: 회원가입 요청에는 저장된 토큰이 있어도 Authorization 헤더를 붙이지 않는다(공개 API, spec 6.11)', async () => {
    saveAccessToken('stale-token');
    let authorization: string | null = 'not-called';
    server.use(
      http.post('/api/auth/signup', ({ request }) => {
        authorization = request.headers.get('Authorization');
        return HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '커튼콜관객' }, { status: 201 });
      }),
    );

    await signup({ username: 'curtain_fan', password: 'pass-word1!', nickname: '커튼콜관객' });

    expect(authorization).toBeNull();
  });

  it.each([
    [409, 'USERNAME_TAKEN'],
    [409, 'NICKNAME_TAKEN'],
    [400, 'INVALID_INPUT'],
  ])('%s %s(R8의 중복 포함)는 그 code의 ApiError로 넘긴다', async (status, code) => {
    server.use(http.post('/api/auth/signup', () => HttpResponse.json({ status, code }, { status })));

    await expect(signup({ username: 'curtain_fan', password: 'pass-word1!', nickname: '커튼콜관객' })).rejects.toMatchObject({
      status,
      code,
    });
  });
});

describe('로그인 응답의 staff(spec 6.1)', () => {
  it('R6: 직원 계정의 로그인 응답(staff true)을 그대로 돌려준다', async () => {
    server.use(
      http.post('/api/auth/login', () =>
        HttpResponse.json({ accessToken: 'token-1', expiresIn: 3600, nickname: '입장 직원', staff: true }),
      ),
    );

    await expect(login({ username: 'staff.demo', password: 'password1' })).resolves.toMatchObject({ staff: true });
  });
});
