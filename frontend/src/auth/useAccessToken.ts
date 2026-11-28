import { useSyncExternalStore } from 'react';
import { getAccessToken, getNickname, subscribeAccessToken } from './tokenStorage';

/** 지금 저장된 액세스 토큰. 로그인·로그아웃·401 AUTH_REQUIRED로 토큰이 바뀌면 다시 그린다. */
export function useAccessToken(): string | null {
  return useSyncExternalStore(subscribeAccessToken, getAccessToken);
}

/** 지금 저장된 닉네임. 로그인·가입·로그아웃·401 AUTH_REQUIRED로 바뀌면 다시 그린다. */
export function useNickname(): string | null {
  return useSyncExternalStore(subscribeAccessToken, getNickname);
}
