import { useSyncExternalStore } from 'react';
import { getAccessToken, getNickname, isStaff, subscribeAccessToken } from './tokenStorage';

/** 지금 저장된 액세스 토큰. 로그인·로그아웃·401 AUTH_REQUIRED로 토큰이 바뀌면 다시 그린다. */
export function useAccessToken(): string | null {
  return useSyncExternalStore(subscribeAccessToken, getAccessToken);
}

/** 지금 저장된 닉네임. 로그인·가입·로그아웃·401 AUTH_REQUIRED로 바뀌면 다시 그린다. */
export function useNickname(): string | null {
  return useSyncExternalStore(subscribeAccessToken, getNickname);
}

/** 저장한 계정이 직원인지(spec 7.1). 로그인·로그아웃·401 AUTH_REQUIRED로 바뀌면 다시 그린다. */
export function useStaff(): boolean {
  return useSyncExternalStore(subscribeAccessToken, isStaff);
}
