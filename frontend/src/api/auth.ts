import { apiRequest } from './client';

export interface LoginRequest {
  username: string;
  password: string;
}

/**
 * POST /api/auth/login의 200 응답(spec 6.1). expiresIn은 초 단위다.
 * nickname은 헤더에 "OO님"으로 보여 준다. 이 기능 전의 백엔드는 주지 않았으므로 없을 수도 있게 둔다.
 */
export interface LoginResponse {
  accessToken: string;
  expiresIn: number;
  nickname?: string;
  /** 직원(spec 3.4)이면 true. 가입 응답은 늘 false이고, 이 기능 전의 백엔드는 주지 않았으므로 없을 수도 있게 둔다(spec 6.1·7.1). */
  staff?: boolean;
}

/** POST /api/auth/signup 요청(spec 6.11). 비밀번호 확인은 화면에서만 비교하고 보내지 않는다. */
export interface SignupRequest {
  username: string;
  password: string;
  nickname: string;
}

/** POST /api/auth/signup의 201 응답. 로그인 응답과 같은 모양이다(spec 6.11). */
export type SignupResponse = LoginResponse;

/**
 * 로그인한다. 공개 API이므로 저장된 토큰을 붙이지 않는다(auth: false).
 * 실패는 ApiError로 넘긴다: 400 INVALID_INPUT, 401 INVALID_CREDENTIALS, 응답 없음 등.
 */
export function login(request: LoginRequest): Promise<LoginResponse> {
  return apiRequest<LoginResponse>('/api/auth/login', { method: 'POST', body: request, auth: false });
}

/**
 * 회원가입한다. 성공하면 곧바로 로그인된 상태가 되는 토큰을 받는다. 공개 API이므로 저장된 토큰을 붙이지 않는다(auth: false).
 * 실패는 ApiError로 넘긴다: 400 INVALID_INPUT, 409 USERNAME_TAKEN·NICKNAME_TAKEN(R8), 응답 없음 등.
 */
export function signup(request: SignupRequest): Promise<SignupResponse> {
  return apiRequest<SignupResponse>('/api/auth/signup', { method: 'POST', body: request, auth: false });
}
