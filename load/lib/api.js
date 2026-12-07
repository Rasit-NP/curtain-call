// k6 시나리오가 함께 쓰는 API 도우미. 요청 모양과 오류 응답(ProblemDetail + code)은 docs/spec.md 6장을 따른다.
//
// - 주소는 load/run.sh가 넘기는 BASE_URL 하나다(127.0.0.1의 빈 포트에 띄운 이 체크아웃의 백엔드). 배포 서버 주소를 넣지 않는다.
// - 요청마다 name 태그를 붙여 id가 들어간 경로(/api/holds/31)도 한 줄로 모아 지연 시간을 본다.
// - 계정은 가상 사용자마다 따로 만든다(Issue #91: 선점·결제는 사용자 행을 먼저 잠가 계정 하나로는 요청이 줄을 선다).

import { sleep } from 'k6';
import http from 'k6/http';
import { Counter } from 'k6/metrics';

import { CHECK_IN_MIN_LEAD_MS, checkInWaitMs } from './check-in-wait.js';

export const BASE_URL = __ENV.BASE_URL;
if (!BASE_URL) {
  throw new Error('BASE_URL이 없다. load/run.sh(./scripts/verify.sh load)로 실행한다.');
}

// 테스트 계정의 비밀번호. 실행마다 새로 만드는 임시 DB에만 들어가는 시험용 값이다(가입 규칙: ASCII 출력 문자 8~64자, 아이디와 다름).
export const PASSWORD = 'load-test-pw';

// 5xx와 연결 실패(status 0)는 어느 시나리오에서든 0건이어야 한다. 임계값 count==0으로 건다.
export const serverErrors = new Counter('server_errors');

// 409는 규칙대로 거절한 응답이라 실패로 세지 않는다. http_req_failed는 그 밖의 상태(4xx·5xx·연결 실패)만 센다.
http.setResponseCallback(http.expectedStatuses(200, 201, 204, 409));

const JSON_HEADERS = { 'Content-Type': 'application/json' };

export function auth(token, extra) {
  return Object.assign({ Authorization: `Bearer ${token}` }, extra || {});
}

/** http.batch에 넣을 요청 하나. name은 지연 시간을 모으는 태그다. */
export function req(method, path, name, body, headers) {
  return {
    method,
    url: `${BASE_URL}${path}`,
    body: body === undefined ? null : JSON.stringify(body),
    params: { headers: Object.assign({}, body === undefined ? {} : JSON_HEADERS, headers || {}), tags: { name } },
  };
}

/** 요청 하나를 보내고 5xx·연결 실패를 센다. */
export function send(method, path, name, body, headers) {
  const r = req(method, path, name, body, headers);
  const res = http.request(r.method, r.url, r.body, r.params);
  countServerError(res);
  return res;
}

/** 요청 여러 개를 동시에 보낸다(연결을 따로 열어 함께 보낸다). 응답 순서는 요청 순서와 같다. */
export function sendBatch(requests) {
  const responses = http.batch(requests);
  responses.forEach(countServerError);
  return responses;
}

function countServerError(res) {
  if (res.status === 0 || res.status >= 500) {
    serverErrors.add(1, { status: String(res.status) });
  }
}

export function body(res) {
  try {
    return res.json();
  } catch (e) {
    return null;
  }
}

/** 오류 응답의 code. 없으면 빈 문자열. */
export function code(res) {
  const b = body(res);
  return b && typeof b.code === 'string' ? b.code : '';
}

/** "201×1, 409 SEAT_ALREADY_HELD×19"처럼 응답을 상태·code별로 센 글. 실패한 검사의 원인을 로그에 남길 때 쓴다. */
export function tally(responses) {
  const counts = {};
  responses.forEach((res) => {
    const key = res.status >= 400 ? `${res.status} ${code(res)}`.trim() : String(res.status);
    counts[key] = (counts[key] || 0) + 1;
  });
  return Object.keys(counts).sort().map((k) => `${k}×${counts[k]}`).join(', ');
}

export function signupRequest(username, nickname) {
  return req('POST', '/api/auth/signup', 'POST /api/auth/signup', { username, password: PASSWORD, nickname });
}

/**
 * 계정을 만들고 액세스 토큰을 돌려준다. accounts는 [{username, nickname}]. 가입은 비밀번호 해시 때문에 무거우므로 chunk개씩 동시에 보낸다.
 * 하나라도 201이 아니면 멈춘다(시나리오가 전제를 갖추지 못했다).
 */
export function signUpAll(accounts, chunk) {
  const tokens = [];
  for (let i = 0; i < accounts.length; i += chunk) {
    const part = accounts.slice(i, i + chunk);
    const responses = sendBatch(part.map((a) => signupRequest(a.username, a.nickname)));
    responses.forEach((res, j) => {
      if (res.status !== 201) {
        throw new Error(`계정을 만들지 못했다(${part[j].username}): ${res.status} ${res.body}`);
      }
      tokens.push(body(res).accessToken);
    });
  }
  return tokens;
}

/** 로그인해 액세스 토큰을 돌려준다(spec 6.1). 200이 아니면 멈춘다(시나리오가 전제를 갖추지 못했다). */
export function login(username, password) {
  const res = send('POST', '/api/auth/login', 'POST /api/auth/login', { username, password });
  if (res.status !== 200) {
    throw new Error(`로그인하지 못했다(${username}): ${res.status} ${res.body}`);
  }
  return body(res).accessToken;
}

export function listPerformances() {
  const res = send('GET', '/api/performances', 'GET /api/performances');
  if (res.status !== 200) {
    throw new Error(`공연 목록을 읽지 못했다: ${res.status} ${res.body}`);
  }
  return body(res);
}

export function performanceDetail(id) {
  return send('GET', `/api/performances/${id}`, 'GET /api/performances/{id}');
}

/** 공연의 좌석을 id로 찾는 표. */
export function seatsById(detailRes) {
  const map = {};
  (body(detailRes).seats || []).forEach((s) => {
    map[s.id] = s;
  });
  return map;
}

export function availableSeatIds(detailRes) {
  const b = body(detailRes);
  return b && b.seats ? b.seats.filter((s) => s.status === 'AVAILABLE').map((s) => s.id) : [];
}

export function holdRequest(token, performanceId, seatIds) {
  return req('POST', '/api/holds', 'POST /api/holds', { performanceId, seatIds }, auth(token));
}

/** 대기열 줄 서기(spec 6.17): 200 { status: WAITING | ADMITTED, ahead }. 이미 줄에 있거나 입장해 있으면 그대로다. */
export function enterQueueRequest(token, performanceId) {
  return req('POST', `/api/performances/${performanceId}/queue`, 'POST /api/performances/{id}/queue', undefined, auth(token));
}

/** 대기열 순서 확인(spec 6.17): 200 QueueStatus, 줄에 없으면 404 NOT_FOUND. 기다리는 사람의 '아직 기다린다' 신호다. */
export function checkQueueRequest(token, performanceId) {
  return req('GET', `/api/performances/${performanceId}/queue`, 'GET /api/performances/{id}/queue', undefined, auth(token));
}

/** 대기열에서 나가기·입장 반납(spec 6.17): 204. 줄에 없어도 204다. */
export function leaveQueueRequest(token, performanceId) {
  return req('DELETE', `/api/performances/${performanceId}/queue`, 'DELETE /api/performances/{id}/queue', undefined, auth(token));
}

/** 대기열 응답(200)을 'ADMITTED 0'·'WAITING 3'처럼 한 줄로. 200이 아니면 '상태 code'. */
export function queueStatus(res) {
  if (res.status !== 200) return `${res.status} ${code(res)}`.trim();
  const b = body(res);
  return b ? `${b.status} ${b.ahead}` : '';
}

/**
 * 사용자들을 공연에 줄 세워 모두 입장시킨다(R13: 선점은 입장한 사용자만). 입장 인원은 API에 나오지 않으므로(spec 5장) 한 명이라도 기다리면
 * 모두 줄에서 빼고 false를 돌려준다(그 공연은 입장 인원이 작다). 줄 서기는 50개씩 동시에 보낸다.
 */
export function admitAll(tokens, performanceId) {
  const statuses = [];
  for (let i = 0; i < tokens.length; i += 50) {
    sendBatch(tokens.slice(i, i + 50).map((t) => enterQueueRequest(t, performanceId))).forEach((res) => statuses.push(queueStatus(res)));
  }
  if (statuses.every((s) => s === 'ADMITTED 0')) return true;
  if (statuses.some((s) => !s.startsWith('ADMITTED') && !s.startsWith('WAITING'))) {
    throw new Error(`공연 ${performanceId}에 줄을 서지 못했다: ${statuses.join(', ')}`);
  }
  for (let i = 0; i < tokens.length; i += 50) {
    sendBatch(tokens.slice(i, i + 50).map((t) => leaveQueueRequest(t, performanceId)));
  }
  return false;
}

/** 결제 준비(spec 6.7): 201 { orderId, orderName, amount, gateway, clientKey }. 토스 결제창을 열기 전에 부른다. */
export function prepareRequest(token, holdId) {
  return req('POST', '/api/payments', 'POST /api/payments', { holdId }, auth(token));
}

/**
 * 결제 승인(spec 6.7): 결제창이 돌려준 주문 번호·결제 키·금액. 주문 번호가 멱등 키다(R5). 임시 환경은 가짜 토스라 결제 키를 검사하지 않으므로
 * 측정이 만든 값({@link fakePaymentKey})을 쓴다(결정 0573의 4번). 스테이징(토스 테스트 모드)에서는 결제창을 거칠 수 없어 부르지 않는다(결정 0570의 6번).
 */
export function confirmRequest(token, order, paymentKey) {
  return req('POST', '/api/payments/confirm', 'POST /api/payments/confirm',
    { orderId: order.orderId, paymentKey, amount: order.amount }, auth(token));
}

/** 가짜 결제창의 '승인'이 붙이는 것과 같은 꼴의 결제 키(spec 7.3: fake_<…>). 같은 주문에는 같은 값이라 다시 보내면 같은 요청이다. */
export function fakePaymentKey(order) {
  return `fake_${order.orderId}`;
}

export function release(token, holdId) {
  return send('DELETE', `/api/holds/${holdId}`, 'DELETE /api/holds/{id}', undefined, auth(token));
}

export function getHold(token, holdId) {
  return send('GET', `/api/holds/${holdId}`, 'GET /api/holds/{id}', undefined, auth(token));
}

export function myReservations(token) {
  return send('GET', '/api/reservations', 'GET /api/reservations', undefined, auth(token));
}

/** 예매 취소(spec 6.13). 요청 본문과 Idempotency-Key는 없다. 성공과 이미 취소한 예매는 204다. */
export function cancelRequest(token, reservationId) {
  return req('POST', `/api/reservations/${reservationId}/cancel`, 'POST /api/reservations/{id}/cancel', undefined, auth(token));
}

/** 예매 선물(spec 6.15). 본문은 받는 사람의 닉네임이다. 성공과 이미 이 받는 사람에게 선물함은 204다. */
export function giftRequest(token, reservationId, recipientNickname) {
  return req('POST', `/api/reservations/${reservationId}/gift`, 'POST /api/reservations/{id}/gift', { recipientNickname }, auth(token));
}

/** 좌석을 골라 하는 예매 선물(spec 6.15, Issue #166). 고른 좌석이 그 예매의 일부면 예매를 나눠 받는 사람의 새 예매를 만든다(나눠 선물). */
export function giftSeatsRequest(token, reservationId, recipientNickname, seatIds) {
  return req('POST', `/api/reservations/${reservationId}/gift`, 'POST /api/reservations/{id}/gift', { recipientNickname, seatIds }, auth(token));
}

/** 예매 상세(spec 6.14): 입장 코드(entryCode)와 입장 시각(checkedInAt)이 있다. */
export function reservationDetail(token, reservationId) {
  return send('GET', `/api/reservations/${reservationId}`, 'GET /api/reservations/{id}', undefined, auth(token));
}

/** 입장 처리(spec 6.18): 직원이 회차를 골라 입장 코드로 표를 확인한다. 200 CheckIn, 거절은 409·404(덧붙임 checkedInAt 등). */
export function checkInRequest(staffToken, performanceId, entryCode) {
  return req('POST', `/api/staff/performances/${performanceId}/check-ins`, 'POST /api/staff/performances/{id}/check-ins', { entryCode }, auth(staffToken));
}

/**
 * 입장 처리 시험 회차(spec 6.9, e2e 프로필에만 있는 시험 API)를 얻는다. 시작까지 10분보다 짧게 남았으면(자정 근처) 그 날이 끝난 뒤까지 기다렸다가 다시 부른다
 * (가장 오래 10분 5초, 결정 0711의 4번). 200이 아니거나 다시 받은 회차도 10분보다 짧게 남았으면 멈춘다. PerformanceSummary를 돌려준다.
 */
export function checkInPerformance() {
  let performance = callCheckInPerformance();
  const waitMs = checkInWaitMs(Date.parse(performance.startsAt), Date.now());
  if (waitMs > 0) {
    console.log(`입장 처리 시험 회차(${performance.startsAt})의 시작이 가까워 ${Math.ceil(waitMs / 1000)}초 기다렸다가 다음 날 회차를 만든다`);
    sleep(waitMs / 1000);
    performance = callCheckInPerformance();
    if (Date.parse(performance.startsAt) - Date.now() < CHECK_IN_MIN_LEAD_MS) {
      throw new Error(`기다린 뒤에도 시험 회차(${performance.startsAt})의 시작까지 10분보다 짧게 남았다`);
    }
  }
  return performance;
}

function callCheckInPerformance() {
  const res = send('POST', '/api/test-support/check-in-performance', 'POST /api/test-support/check-in-performance');
  const b = body(res);
  if (res.status !== 200 || !b || typeof b.startsAt !== 'string') {
    throw new Error(`입장 처리 시험 회차를 얻지 못했다: ${res.status} ${res.body}`);
  }
  return b;
}

/**
 * 이 요청에서 규칙대로 나올 수 있는 상태를 정한다(http_req_failed에 세지 않는다). 기본 기대 상태(200·201·204·409) 밖의 상태가 규칙의 정상 결과인 요청에 쓴다.
 * 예: 같은 예매의 선물과 취소가 겹치면 진 쪽은 404 NOT_FOUND다(spec 2.4 R10).
 */
export function expecting(request, ...statuses) {
  request.params.responseCallback = http.expectedStatuses(...statuses);
  return request;
}

