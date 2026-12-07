import { describe, expect, it } from 'vitest';
import {
  ACCESS_TOKEN_KEY,
  clearAccessToken,
  getAccessToken,
  getNickname,
  isStaff,
  NICKNAME_KEY,
  saveAccessToken,
  STAFF_KEY,
  subscribeAccessToken,
} from './tokenStorage';

describe('액세스 토큰 저장', () => {
  it('저장한 적이 없으면 null을 돌려준다', () => {
    expect(getAccessToken()).toBeNull();
  });

  it('저장한 토큰을 읽는다', () => {
    saveAccessToken('token-1');

    expect(getAccessToken()).toBe('token-1');
  });

  it('토큰은 localStorage에 저장돼 새로고침 뒤에도 남는다', () => {
    saveAccessToken('token-1');

    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBe('token-1');
  });

  it('다시 저장하면 새 토큰으로 바뀐다', () => {
    saveAccessToken('token-1');
    saveAccessToken('token-2');

    expect(getAccessToken()).toBe('token-2');
  });

  it('지우면 null을 돌려주고 localStorage에서도 사라진다', () => {
    saveAccessToken('token-1');

    clearAccessToken();

    expect(getAccessToken()).toBeNull();
    expect(localStorage.getItem(ACCESS_TOKEN_KEY)).toBeNull();
  });
});

describe('액세스 토큰 변경 알림', () => {
  it('토큰을 저장하거나 지우면 구독한 함수에 알리고, 구독을 끊으면 알리지 않는다', () => {
    const seen: (string | null)[] = [];
    const unsubscribe = subscribeAccessToken(() => seen.push(getAccessToken()));

    saveAccessToken('token-1');
    clearAccessToken();
    unsubscribe();
    saveAccessToken('token-2');

    expect(seen).toEqual(['token-1', null]);
  });
});

describe('닉네임 저장(로그인·가입 응답의 nickname, 결정 0270)', () => {
  it('토큰과 함께 저장한 닉네임을 읽고, localStorage에 남아 새로고침 뒤에도 남는다', () => {
    saveAccessToken('token-1', '시연관객');

    expect(getAccessToken()).toBe('token-1');
    expect(getNickname()).toBe('시연관객');
    expect(localStorage.getItem(NICKNAME_KEY)).toBe('시연관객');
  });

  it('저장한 적이 없으면 null이다(이 기능 전에 로그인한 사람)', () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'old-token');

    expect(getNickname()).toBeNull();
  });

  it('닉네임 없이 토큰만 저장하면 전에 저장한 닉네임을 지운다(다른 계정의 닉네임이 남지 않게)', () => {
    saveAccessToken('token-1', '시연관객');

    saveAccessToken('token-2');

    expect(getAccessToken()).toBe('token-2');
    expect(getNickname()).toBeNull();
    expect(localStorage.getItem(NICKNAME_KEY)).toBeNull();
  });

  it('빈 닉네임은 저장하지 않는다', () => {
    saveAccessToken('token-1', '');

    expect(getNickname()).toBeNull();
  });

  it('토큰을 지우면(로그아웃, AUTH_REQUIRED) 닉네임도 지운다', () => {
    saveAccessToken('token-1', '시연관객');

    clearAccessToken();

    expect(getNickname()).toBeNull();
    expect(localStorage.getItem(NICKNAME_KEY)).toBeNull();
  });

  it('토큰과 닉네임을 함께 저장하면 구독한 함수에 한 번만 알리고, 알릴 때는 둘 다 바뀌어 있다', () => {
    const seen: [string | null, string | null][] = [];
    const unsubscribe = subscribeAccessToken(() => seen.push([getAccessToken(), getNickname()]));

    saveAccessToken('token-1', '시연관객');
    unsubscribe();

    expect(seen).toEqual([['token-1', '시연관객']]);
  });
});

describe('직원인지 저장(로그인 응답의 staff, spec 7.1)', () => {
  it('R6: 토큰과 함께 staff true를 저장하면 직원이고, localStorage에 남아 새로고침 뒤에도 남는다', () => {
    saveAccessToken('token-1', '입장 직원', true);

    expect(isStaff()).toBe(true);
    expect(localStorage.getItem(STAFF_KEY)).not.toBeNull();
  });

  it.each([
    ['staff false', false],
    ['staff 없음(가입 응답, 이 기능 전의 응답)', undefined],
  ])('%s로 저장하면 직원이 아니고, 전에 저장한 직원 표시를 지운다(다른 계정의 표시가 남지 않게)', (_, staff) => {
    saveAccessToken('token-1', '입장 직원', true);

    saveAccessToken('token-2', '시연관객', staff);

    expect(isStaff()).toBe(false);
    expect(localStorage.getItem(STAFF_KEY)).toBeNull();
  });

  it('저장한 적이 없으면(이 기능 전에 로그인한 사람) 직원이 아니다', () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'old-token');

    expect(isStaff()).toBe(false);
  });

  it('localStorage에 알 수 없는 값이 있으면 직원이 아니다', () => {
    localStorage.setItem(ACCESS_TOKEN_KEY, 'token-1');
    localStorage.setItem(STAFF_KEY, 'yes');

    expect(isStaff()).toBe(false);
  });

  it('R6: 토큰을 지우면(로그아웃, AUTH_REQUIRED) 직원 표시도 지운다', () => {
    saveAccessToken('token-1', '입장 직원', true);

    clearAccessToken();

    expect(isStaff()).toBe(false);
    expect(localStorage.getItem(STAFF_KEY)).toBeNull();
  });

  it('토큰·닉네임·직원 표시를 함께 저장하면 한 번만 알리고, 알릴 때는 모두 바뀌어 있다', () => {
    const seen: [string | null, boolean][] = [];
    const unsubscribe = subscribeAccessToken(() => seen.push([getAccessToken(), isStaff()]));

    saveAccessToken('token-1', '입장 직원', true);
    unsubscribe();

    expect(seen).toEqual([['token-1', true]]);
  });
});
