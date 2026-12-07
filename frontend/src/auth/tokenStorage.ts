// 액세스 토큰과 닉네임, 직원인지는 여기서만 localStorage에 읽고 쓴다(frontend/CLAUDE.md). ESLint가 다른 폴더의 접근을 막는다.

export const ACCESS_TOKEN_KEY = 'curtain-call.accessToken';

/** 로그인·가입 응답의 닉네임. 헤더가 "OO님"으로 보여 준다(spec 6.1·7.8, 결정 0270). 내 정보 API가 없어 토큰과 함께 저장한다. */
export const NICKNAME_KEY = 'curtain-call.nickname';

/**
 * 로그인 응답의 staff(직원인지, spec 6.1·7.1). 직원이면 'true'를 두고, 아니면 두지 않는다.
 * 화면은 이 값으로 직원 화면에 보내고 헤더를 바꾼다(spec 7.8). 서버는 요청마다 따로 판정한다(spec 3.4).
 */
export const STAFF_KEY = 'curtain-call.staff';

type Listener = () => void;

const listeners = new Set<Listener>();

/**
 * 로그인·가입 응답의 토큰과 닉네임, 직원인지를 함께 저장하고 한 번만 알린다. 알림을 받을 때는 모두 바뀌어 있다.
 * 닉네임이 없거나 비었으면 전에 저장한 닉네임을 지운다. 다른 계정의 닉네임이 남아 헤더에 보이지 않게 한다.
 * staff가 true가 아니면(false, 없음: 가입 응답과 이 기능 전의 응답) 직원이 아닌 것으로 저장한다(spec 7.1).
 */
export function saveAccessToken(token: string, nickname?: string | null, staff?: boolean): void {
  localStorage.setItem(ACCESS_TOKEN_KEY, token);
  if (typeof nickname === 'string' && nickname !== '') {
    localStorage.setItem(NICKNAME_KEY, nickname);
  } else {
    localStorage.removeItem(NICKNAME_KEY);
  }
  if (staff === true) {
    localStorage.setItem(STAFF_KEY, 'true');
  } else {
    localStorage.removeItem(STAFF_KEY);
  }
  notify();
}

export function getAccessToken(): string | null {
  return localStorage.getItem(ACCESS_TOKEN_KEY);
}

/** 저장된 닉네임. 없으면 null이다(이 기능을 배포하기 전에 로그인해 다시 로그인하지 않은 사람). */
export function getNickname(): string | null {
  return localStorage.getItem(NICKNAME_KEY);
}

/** 저장한 계정이 직원인지. 저장한 값이 없거나(이 기능 전에 로그인한 사람) 알 수 없는 값이면 false다(spec 7.1). */
export function isStaff(): boolean {
  return localStorage.getItem(STAFF_KEY) === 'true';
}

/** 토큰과 닉네임, 직원인지를 함께 지운다(로그아웃, 401 AUTH_REQUIRED, spec 7.8). */
export function clearAccessToken(): void {
  localStorage.removeItem(ACCESS_TOKEN_KEY);
  localStorage.removeItem(NICKNAME_KEY);
  localStorage.removeItem(STAFF_KEY);
  notify();
}

/**
 * 이 앱에서 토큰을 저장하거나 지울 때(로그인, 가입, 로그아웃, 401 AUTH_REQUIRED) 부를 함수를 등록하고, 등록을 끊는 함수를 돌려준다.
 * 공통 헤더가 '로그인'·'로그아웃'과 "OO님"을 바로 바꾸는 데 쓴다(useAccessToken, useNickname).
 */
export function subscribeAccessToken(listener: Listener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function notify(): void {
  for (const listener of [...listeners]) {
    listener();
  }
}
