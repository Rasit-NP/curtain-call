import { handleAuthRequired } from '../auth/authRequired';
import { getAccessToken } from '../auth/tokenStorage';
import { ApiError, isErrorCode, NO_RESPONSE, type ApiErrorCode, type ErrorCode } from './errors';

/** 응답을 기다리는 최대 시간. 넘으면 요청을 끊고 응답 없음으로 본다(spec 7.5). */
export const REQUEST_TIMEOUT_MS = 10_000;

/** API 경로. 개발 서버 프록시를 거치도록 /api로 시작하는 상대 경로만 받는다. */
export type ApiPath = `/api/${string}`;

export interface ApiRequestOptions {
  method?: 'GET' | 'POST' | 'DELETE';
  /** JSON으로 보낼 본문 */
  body?: unknown;
  /**
   * 로그인이 필요한 API인지. true면 저장된 토큰을 Authorization 헤더로 붙인다.
   * 공개 API에 토큰을 붙이면 잘못되거나 만료된 토큰 때문에 401이 날 수 있어 붙이지 않는다(spec 3장, R6).
   * 기본값을 두지 않아 호출하는 쪽이 매번 정하게 한다.
   */
  auth: boolean;
  headers?: Record<string, string>;
  /**
   * 화면(페이지)을 떠나도 요청이 끝까지 가게 한다(fetch keepalive). 응답을 기다리지 않고 떠나는 요청(대기열 나가기, spec 7.2)에 쓴다.
   * 본문이 작은 요청만 쓸 수 있다(브라우저 제한 64KiB).
   */
  keepalive?: boolean;
  /**
   * 401 AUTH_REQUIRED를 받았을 때 로그인 화면으로 보낼지. 기본은 보낸다(spec 3.3). false면 토큰만 지운다.
   * 화면을 떠난 뒤 응답을 기다리지 않고 보낸 요청(대기열 나가기)이 사용자를 고른 화면에서 끌고 가지 않게 한다(결정 0632).
   */
  redirectOnAuthRequired?: boolean;
  /**
   * 저장된 토큰 대신 붙일 토큰(auth가 true일 때). 화면을 떠난 순간의 토큰을 잡아 두었다가 나중에 보내는 요청(대기열 나가기)에 쓴다.
   * 그사이 로그아웃하거나 다른 계정으로 로그인해도 떠난 사용자의 요청으로 간다(결정 0632).
   */
  token?: string;
}

/**
 * API를 호출한다. fetch는 여기서만 부른다.
 * - 성공(2xx): JSON 본문을 돌려준다. 본문이 없으면(204) undefined.
 * - 오류 응답: ApiError(status, code). 본문에 오류 코드 표의 code가 없으면 INTERNAL_ERROR로 본다.
 *   단, code가 없는 502·503·504는 중간 서버(개발 서버 프록시 등)가 만든 응답이라 NO_RESPONSE로 본다(결정 0133).
 *   code가 AUTH_REQUIRED면 넘기기 전에 토큰을 지우고 로그인 화면으로 보내도록 알린다(handleAuthRequired).
 * - 응답 없음(네트워크 오류, 10초 시간 초과): ApiError(null, NO_RESPONSE)
 */
export async function apiRequest<T>(path: ApiPath, options: ApiRequestOptions): Promise<T> {
  if (!path.startsWith('/api/')) {
    throw new Error(`API 경로는 /api/로 시작하는 상대 경로여야 합니다: ${path}`);
  }

  const headers = new Headers(options.headers);
  if (options.body !== undefined) {
    headers.set('Content-Type', 'application/json');
  }
  // 보낸 토큰을 기억해 두고, AUTH_REQUIRED를 받았을 때 그 사이 다시 로그인했는지 판단한다(handleAuthRequired).
  const sentToken = options.auth ? (options.token ?? getAccessToken()) : null;
  if (sentToken !== null) {
    headers.set('Authorization', `Bearer ${sentToken}`);
  }

  // 본문 직렬화와 Request 생성은 try 밖에서 한다. 직렬화할 수 없는 본문이나 GET 요청의 본문 같은 호출 실수가
  // '응답 없음'으로 바뀌면, 결제 화면이 요청을 보내지도 않았는데 같은 멱등 키로 다시 보낸다(R5).
  const controller = new AbortController();
  const request = new Request(new URL(path, window.location.href), {
    method: options.method ?? 'GET',
    headers,
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
    keepalive: options.keepalive ?? false,
    signal: controller.signal,
  });

  const timer = setTimeout(() => controller.abort(), REQUEST_TIMEOUT_MS);
  try {
    let response: Response;
    try {
      response = await fetch(request);
    } catch (cause) {
      throw new ApiError(NO_RESPONSE, null, { cause });
    }

    if (!response.ok) {
      const code = (await errorCodeOf(response)) ?? fallbackCodeOf(response.status);
      // 토큰 삭제와 로그인 이동은 code로만 판단한다. 로그인 실패(INVALID_CREDENTIALS)도 401이기 때문이다(spec 3.3, 결정 0008).
      if (code === 'AUTH_REQUIRED') {
        handleAuthRequired(sentToken, options.redirectOnAuthRequired ?? true);
      }
      throw new ApiError(code, response.status);
    }
    return (await successBodyOf(response)) as T;
  } finally {
    clearTimeout(timer);
  }
}

/** 오류 응답 본문의 code. 본문이 JSON이 아니거나 오류 코드 표의 code가 없으면 null이다. */
async function errorCodeOf(response: Response): Promise<ErrorCode | null> {
  const body = await readJson(response);
  const code = typeof body === 'object' && body !== null ? (body as { code?: unknown }).code : undefined;
  return isErrorCode(code) ? code : null;
}

/** 중간 서버(게이트웨이, 프록시)가 백엔드에 닿지 못했거나 기다리다 끊었을 때 주는 상태 */
const GATEWAY_STATUSES: ReadonlySet<number> = new Set([502, 503, 504]);

/**
 * 본문에 code가 없는 오류 응답의 code. 백엔드는 모든 오류에 code를 붙이므로(spec 3.1) 이런 응답은 백엔드가 만든 것이 아니다.
 * 502·503·504면 백엔드에 닿았는지 알 수 없어 응답 없음으로 본다. 결제 화면은 같은 멱등 키를 다시 쓴다(결정 0133, R5).
 * 그 밖에는 예상하지 못한 오류로 본다(결정 0018).
 */
function fallbackCodeOf(status: number): ApiErrorCode {
  return GATEWAY_STATUSES.has(status) ? NO_RESPONSE : 'INTERNAL_ERROR';
}

async function successBodyOf(response: Response): Promise<unknown> {
  const text = await readText(response);
  if (text === '') return undefined;
  try {
    return JSON.parse(text);
  } catch (cause) {
    throw new ApiError('INTERNAL_ERROR', response.status, { cause });
  }
}

async function readJson(response: Response): Promise<unknown> {
  const text = await readText(response);
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
}

/** 본문을 읽는 중에 연결이 끊기거나 시간 제한에 걸리면 응답 없음으로 본다. */
async function readText(response: Response): Promise<string> {
  try {
    return await response.text();
  } catch (cause) {
    throw new ApiError(NO_RESPONSE, null, { cause });
  }
}
