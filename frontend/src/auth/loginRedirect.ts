import type { Location } from 'react-router';
import { FROM_WORK_STATE, isFromWork } from '../paths';

/** 로그인 화면 경로(spec 7.1) */
export const LOGIN_PATH = '/login';

/** 회원가입 화면 경로(spec 7.1·7.10). 가입하면 곧바로 로그인되므로 로그인 화면과 같은 돌아갈 화면(state)을 쓴다. */
export const SIGNUP_PATH = '/signup';

/**
 * 로그인이 필요한 화면들을 묶는 라우트(가드 RequireAuth)의 handle. 이 표시가 있는 라우트 아래가 로그인이 필요한 화면이다.
 * 401 AUTH_REQUIRED 공통 처리가 지금 화면이 로그인이 필요한 화면일 때만 로그인 화면으로 보낸다(AuthRequiredRedirect, 결정 0634).
 */
export const REQUIRES_LOGIN = { requiresLogin: true } as const;

/** 라우트의 handle이 로그인이 필요한 화면의 표시인지 */
export function requiresLogin(handle: unknown): boolean {
  return isRecord(handle) && handle.requiresLogin === true;
}

/** 로그인 뒤 돌아갈 화면이 없을 때 가는 곳. 공연 목록이다(spec 7.1). */
export const DEFAULT_RETURN_PATH = '/';

/** 로그인 화면이 보여 줄 안내. 지금은 AUTH_REQUIRED(로그인이 필요합니다)뿐이다(spec 7.6). */
export type LoginNotice = 'AUTH_REQUIRED';

/** 로그인 화면으로 보낼 때 라우터의 location state에 담는 값 */
export interface LoginRedirectState {
  /** 로그인 뒤 돌아갈 앱 안의 경로(쿼리·해시 포함) */
  from: string;
  notice?: LoginNotice;
  /** 돌아갈 화면이 작품 화면에서 온 좌석 선택 화면이다. 로그인 뒤에도 그 표시를 이어 준다(결정 0630의 4번). */
  fromWork?: true;
}

/** 지금 화면(location)으로 돌아오도록 로그인 화면에 넘길 state를 만든다. */
export function loginRedirectState(
  location: Pick<Location, 'pathname' | 'search' | 'hash'>,
  notice?: LoginNotice,
): LoginRedirectState {
  const from = `${location.pathname}${location.search}${location.hash}`;
  return notice === undefined ? { from } : { from, notice };
}

/**
 * 가드(RequireAuth)가 로그인 화면으로 보낼 때의 state. 지금 화면으로 돌아오게 하고, 작품 화면에서 온 표시가 있으면 이어 준다.
 * 가드는 지금 기록을 로그인 화면으로 바꾸고(replace) 로그인도 기록을 바꾸므로, 돌아온 화면의 앞 기록은 그대로 작품 화면이다(spec 7.13, 결정 0630의 4번).
 * 회원가입을 거치면 기록이 하나 더 쌓여 이어 주지 않는다(authScreenState).
 */
export function guardRedirectState(location: Pick<Location, 'pathname' | 'search' | 'hash' | 'state'>): LoginRedirectState {
  const state = loginRedirectState(location);
  return isFromWork(location.state) ? { ...state, fromWork: true } : state;
}

/** 로그인 뒤 돌아갈 화면에 넘길 기록 state. 작품 화면에서 온 표시만 이어 준다. */
export function returnStateOf(state: unknown): typeof FROM_WORK_STATE | undefined {
  return isFromWork(state) ? FROM_WORK_STATE : undefined;
}

/**
 * 로그인 뒤 돌아갈 경로. state에 앱 안의 경로가 없으면 공연 목록(/)이다.
 * '//host'나 '/\host'는 브라우저가 다른 사이트 주소로 읽을 수 있어 받지 않는다.
 */
export function returnPathOf(state: unknown): string {
  const from = isRecord(state) ? state.from : undefined;
  if (typeof from !== 'string' || !from.startsWith('/') || from.startsWith('//') || from.startsWith('/\\')) {
    return DEFAULT_RETURN_PATH;
  }
  return from;
}

/**
 * 로그인 화면과 회원가입 화면 사이를 링크로 오갈 때 넘기는 state. 지금 화면이 받은 돌아갈 화면만 넘긴다.
 * 'AUTH_REQUIRED' 안내는 공통 처리가 로그인 화면으로 보냈을 때만 보이므로 넘기지 않는다(spec 7.10).
 */
export function authScreenState(state: unknown): LoginRedirectState {
  return { from: returnPathOf(state) };
}

/** 로그인 화면이 처음에 보여 줄 안내. 없으면 undefined */
export function noticeOf(state: unknown): LoginNotice | undefined {
  return isRecord(state) && state.notice === 'AUTH_REQUIRED' ? 'AUTH_REQUIRED' : undefined;
}

function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}
