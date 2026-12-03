// 전체 측정(수동, ./scripts/verify.sh load-full → load/run.sh full, 워크플로 Load). Issue #91, 결정 0312·0313.
//
// 판정은 정합성만 한다: 5xx·연결 실패, 정해지지 않은 응답(엔드포인트마다 허용한 상태·code 밖), 중복 판매와 끝난 뒤의 데이터 불일치.
// 지연 시간과 처리량은 기록만 한다(load/results/full-report.md, full-summary.json). 결과 해석은 docs/load-testing.md.
//
// 0. warmup(0~20초): 막 뜬 JVM은 클래스 로딩·JIT 전이라 느리다. churn과 같은 일을 초당 50회 해 데운다. 이 구간은 보고서의 지연 시간에 넣지 않는다.
// 1. rush(매진 경쟁, 25초~): 가상 사용자 200명이 한꺼번에 들어와 가장 이른 공연 3개의 좌석을 노린다. 사용자마다 1~2석을 한 번 예매하면 끝이고,
//    좌석이 다 팔리면 포기한다. 선점 → 결제 정보를 입력하는 1~2초 → 결제 준비 → 결제 승인(가짜 토스) → 내 예매 확인. 승인의 30%는 같은 주문 번호로
//    한 번 더 보내 같은 응답인지 본다(R5). 스테이징에서는 결제하지 않는다(아래 '대상').
// 2. churn(선점·해제 반복, 60초~): 나머지 공연에서 도착률을 30초마다 올린다(초당 50 → 100 → 200 → 400회, 마지막 30초는 400회 유지).
//    한 회는 공연 목록 → 상세 → 선점 → 선점 조회 → 해제다. 좌석을 소모하지 않아 끝까지 같은 조건으로 쓰기 경로(사용자 행·좌석 행 잠금)에 부하를 건다.
//    단계(stage 태그)마다 지연 시간을 따로 모아 어디서 늘어나는지 본다.
// 3. 끝난 뒤(teardown): 모든 공연의 좌석과 모든 계정의 예매를 읽어 한 좌석이 두 예매에 들어가지 않았는지, SOLD 좌석과 예매 좌석이 같은지,
//    사용자마다 공연 하나에 4석을 넘지 않는지(R2) 본다.
//
// 대기열(R12·R13, Issue #155): 선점하려면 그 공연에 입장해야 한다. rush·churn은 선점 전에 줄을 서고(입장하면 바로, 기다리면 1초마다 순서를 확인),
// 끝나면 나간다(rush는 결제 승인이 입장을 반납한다). 입장 인원은 API에 나오지 않으므로 setup에서 사용자 몇 명을 줄 세워 보아 줄이 생기는 공연
// (입장 인원이 작은 인기 공연)은 측정 대상에서 뺀다. 이 측정은 좌석 DB 경로의 지연 시간을 지금과 같은 조건으로 재고, 대기열의 효과는 따로 잰다(결정 0622).
//
// 가상 사용자마다 계정을 따로 만든다(setup). 계정 하나로 부하를 걸면 사용자 행 잠금에서 요청이 줄을 선다(Issue #91 '이미 정한 정책').
// 아이디와 닉네임에는 측정마다 다른 표지(시작 시각, 초 단위 36진수 6자)를 붙인다. 데이터가 남는 스테이징에서 다시 측정해도 겹치지 않는다(Issue #143).
//
// 대상(TARGET, 실행기가 넘긴다): local은 이 체크아웃의 백엔드와 임시 DB, staging은 스테이징 서버다(Issue #143, 결정 0565).
// 스테이징에는 측정 밖의 데이터(시연하며 판 좌석, 앞선 측정이 판 좌석)가 있다. 그래서 staging이면 setup에서 이미 팔린 좌석을 적어 두고,
// 끝난 뒤 확인에서 그 좌석은 빼며, 측정 중에 다른 사람이 판 좌석(이 측정의 예매에 없는 새 SOLD)은 정합성 위반이 아니라 기록으로만 센다.
// 스테이징의 결제는 언제나 토스 테스트 모드라 측정 도구가 토스 결제창에서 인증할 수 없다. 그래서 staging의 rush는 선점 → 1~2초 → 해제까지만 하고
// 결제하지 않는다(결정 0570의 6번, Issue #147). 결제 부하는 local(가짜 토스)에서 잰다. 남은 가상 사용자는 지우지 않는다(결정 0561, 초기화는 docs/deploy.md).

import { check, sleep } from 'k6';
import exec from 'k6/execution';
import { Counter, Trend } from 'k6/metrics';

import {
  availableSeatIds, body, checkQueueRequest, code, confirmRequest, enterQueueRequest, fakePaymentKey, getHold, holdRequest, leaveQueueRequest,
  listPerformances, myReservations, performanceDetail, prepareRequest, queueStatus, release, send, sendBatch, signUpAll,
} from './lib/api.js';

const RUSH_USERS = 200;
const HOT_PERFORMANCES = 3;
const WARMUP_VUS = 50;
const CHURN_MAX_VUS = 300;
const RUSH_START = 25; // 초. 데우기(20초)가 끝난 뒤
const CHURN_START = 60; // 초. rush가 끝난 뒤(매진은 보통 10초 안쪽, rush의 상한은 30초)
const CHURN_STAGE_SECONDS = 30;
const CHURN_STAGES = [100, 200, 400, 400]; // 단계마다 끝의 도착률(초당). 시작은 50
const PROBE_USERS = 3; // 입장 인원이 작은 공연을 가려내려고 함께 줄 세워 보는 사용자 수
const RUSH_QUEUE_WAIT_SECONDS = 15; // rush 사용자가 한 공연의 줄에서 기다리는 최대 시간
const ACCOUNTS = WARMUP_VUS + RUSH_USERS + CHURN_MAX_VUS; // 시나리오 사이에 가상 사용자를 다시 쓰지 않아도 모자라지 않게

const unexpected = new Counter('unexpected_responses');
const integrityViolations = new Counter('integrity_violations');
const r5Mismatches = new Counter('r5_retry_mismatches');
const rushBooked = new Counter('rush_booked');
const rushSoldOut = new Counter('rush_sold_out');
const rushHeldOnly = new Counter('rush_held_only'); // 스테이징: 결제하지 않고 선점·해제까지만 한 사용자
const rushAttempts = new Trend('rush_attempts');
const rushBookedAt = new Trend('rush_booked_at', true);
const leftoverHolds = new Counter('leftover_held_seats');
const auditedSeats = new Counter('audited_sold_seats');
const soldBefore = new Counter('sold_before_run'); // 스테이징: 측정 전부터 팔린 좌석(확인에서 뺀다)
const soldByOthers = new Counter('sold_by_others'); // 스테이징: 측정 중 이 측정 밖에서 팔린 좌석(기록만)
const queueWaits = new Counter('queue_waits'); // 줄 서기가 바로 입장하지 못한 수(기록만)
const queueGaveUp = new Counter('queue_gave_up'); // 기다리다 입장하지 못하고 나간 수(기록만)

const SHARED = __ENV.TARGET === 'staging';

// 지연 시간을 요약(handleSummary)에 남기려고 부분 지표를 만든다. 임계값이 아니라 기록용이다(늘 참인 조건).
// 측정 구간(phase:measure, rush·churn)만 모은다. 데우기와 setup·teardown은 넣지 않는다. 가입은 setup에서만 하므로 따로 모은다.
const ENDPOINTS = [
  'GET /api/performances', 'GET /api/performances/{id}', 'POST /api/holds', 'GET /api/holds/{id}',
  'DELETE /api/holds/{id}', 'POST /api/payments', 'POST /api/payments/confirm', 'GET /api/reservations',
  'POST /api/performances/{id}/queue', 'GET /api/performances/{id}/queue', 'DELETE /api/performances/{id}/queue',
];
const recordOnly = {};
function recordSubmetric(selector) {
  recordOnly[`http_req_duration{${selector}}`] = ['max>=0'];
  recordOnly[`http_reqs{${selector}}`] = ['count>=0'];
}
recordSubmetric('phase:measure');
recordSubmetric('name:POST /api/auth/signup');
ENDPOINTS.forEach((name) => recordSubmetric(`name:${name},phase:measure`));
['rush', 'churn'].forEach((s) => recordSubmetric(`scenario:${s}`));
['201', '409'].forEach((st) => {
  recordSubmetric(`name:POST /api/holds,scenario:rush,status:${st}`);
  recordSubmetric(`name:POST /api/holds,scenario:churn,status:${st}`);
});
CHURN_STAGES.forEach((_, i) => recordSubmetric(`scenario:churn,stage:${i + 1}`));

export const options = {
  scenarios: {
    warmup: {
      executor: 'constant-arrival-rate', exec: 'churn', rate: 50, timeUnit: '1s', duration: '20s',
      preAllocatedVUs: 20, maxVUs: WARMUP_VUS, tags: { phase: 'warmup' },
    },
    rush: {
      executor: 'per-vu-iterations', vus: RUSH_USERS, iterations: 1, exec: 'rush', startTime: `${RUSH_START}s`,
      maxDuration: '30s', gracefulStop: '5s', tags: { phase: 'measure' },
    },
    churn: {
      executor: 'ramping-arrival-rate', exec: 'churn', startTime: `${CHURN_START}s`,
      startRate: 50, timeUnit: '1s', preAllocatedVUs: 100, maxVUs: CHURN_MAX_VUS,
      stages: CHURN_STAGES.map((target) => ({ target, duration: `${CHURN_STAGE_SECONDS}s` })),
      gracefulStop: '15s', tags: { phase: 'measure' },
    },
  },
  batch: 50,
  batchPerHost: 50,
  setupTimeout: '5m',
  teardownTimeout: '5m',
  thresholds: Object.assign({
    server_errors: ['count==0'],
    unexpected_responses: ['count==0'],
    integrity_violations: ['count==0'],
    r5_retry_mismatches: ['count==0'],
  }, SHARED ? {} : { 'checks{rule:R5}': ['rate==1'] }, recordOnly), // 스테이징은 결제하지 않아 R5 검사가 없다
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

let loggedUnexpected = 0; // 가상 사용자마다 처음 몇 건만 로그에 남긴다

/** 허용한 응답이 아니면 센다. allowed는 '200'처럼 상태(2xx), 또는 '409 SEAT_ALREADY_HELD'처럼 '상태 code'(4xx·5xx). */
function expect(res, endpoint, allowed) {
  const key = res.status >= 400 ? `${res.status} ${code(res)}` : String(res.status);
  if (allowed.indexOf(key) >= 0) return true;
  unexpected.add(1, { endpoint, response: key });
  if (loggedUnexpected < 3) {
    loggedUnexpected += 1;
    console.error(`정해지지 않은 응답: ${endpoint} → ${key} ${String(res.body).slice(0, 200)}`);
  }
  return false;
}

function pick(list, n) {
  const copy = list.slice();
  const out = [];
  while (out.length < n && copy.length > 0) {
    out.push(copy.splice(Math.floor(Math.random() * copy.length), 1)[0]);
  }
  return out;
}

function between(min, max) {
  return min + Math.random() * (max - min);
}

/** 공연마다 좌석 상태를 읽어 좌석 id → 상태로 돌려준다. 읽지 못한 공연이 있으면 failed가 참이다. */
function seatStatuses(performances) {
  const statusBySeat = {};
  let failed = false;
  performances.forEach((id) => {
    // 확인용 요청은 이름을 따로 붙여 측정한 엔드포인트의 지연 시간에 섞지 않는다.
    const detail = send('GET', `/api/performances/${id}`, 'audit');
    if (detail.status !== 200) {
      failed = true;
      return;
    }
    body(detail).seats.forEach((s) => {
      statusBySeat[s.id] = s.status;
    });
  });
  return { statusBySeat, failed };
}

/** 대기열에 줄을 서서 입장할 때까지 기다린다(1초마다 순서 확인, 최대 waitSeconds초). 입장하면 true, 못 하면 줄에서 나가고 false. */
function enterQueue(token, perf, waitSeconds) {
  const entered = sendBatch([enterQueueRequest(token, perf)])[0];
  if (!expect(entered, 'POST /api/performances/{id}/queue', ['200'])) return false;
  if (queueStatus(entered) === 'ADMITTED 0') return true;
  queueWaits.add(1);
  for (let waited = 0; waited < waitSeconds; waited++) {
    sleep(1);
    const checked = sendBatch([checkQueueRequest(token, perf)])[0];
    if (!expect(checked, 'GET /api/performances/{id}/queue', ['200'])) return false;
    if (queueStatus(checked) === 'ADMITTED 0') return true;
  }
  leaveQueue(token, perf);
  queueGaveUp.add(1);
  return false;
}

function leaveQueue(token, perf) {
  expect(sendBatch([leaveQueueRequest(token, perf)])[0], 'DELETE /api/performances/{id}/queue', ['204']);
}

/** 사용자 몇 명을 함께 줄 세워 줄이 생기는(입장 인원이 작은) 공연인지 본다. 본 뒤 모두 나간다. */
function hasSmallCapacity(tokens, perf) {
  const statuses = sendBatch(tokens.map((t) => enterQueueRequest(t, perf))).map(queueStatus);
  sendBatch(tokens.map((t) => leaveQueueRequest(t, perf)));
  if (statuses.some((st) => !st.startsWith('ADMITTED') && !st.startsWith('WAITING'))) {
    throw new Error(`공연 ${perf}에 줄을 서지 못했다: ${statuses.join(', ')}`);
  }
  return statuses.some((st) => st !== 'ADMITTED 0');
}

export function setup() {
  // 측정마다 다른 표지: 아이디 'f' + 표지 6자 + 순번 3자리(4~20자 규칙), 닉네임 '부하' + 표지 6자 + 순번 36진수 2자(2~10자 규칙).
  const tag = Math.floor(Date.now() / 1000).toString(36).slice(-6);
  const pad = (n) => String(n).padStart(3, '0');
  const tokens = signUpAll(
    Array.from({ length: ACCOUNTS + PROBE_USERS }, (_, i) => ({ username: `f${tag}${pad(i)}`, nickname: `부하${tag}${i.toString(36).padStart(2, '0')}` })), 20);
  const probeTokens = tokens.splice(ACCOUNTS, PROBE_USERS);
  const allPerformances = listPerformances().map((p) => p.id);
  // 입장 인원이 작은 공연은 측정 대상(rush·churn)에서 뺀다. 끝난 뒤 정합성 확인은 모든 공연을 본다.
  const performances = allPerformances.filter((id) => !hasSmallCapacity(probeTokens, id));
  if (performances.length <= HOT_PERFORMANCES) {
    throw new Error(`공연이 ${HOT_PERFORMANCES + 1}개 이상 있어야 한다: ${performances.length}개`);
  }
  let soldAtStart = [];
  if (SHARED) {
    const before = seatStatuses(allPerformances);
    if (before.failed) throw new Error('측정 전 좌석 상태를 읽지 못했다');
    soldAtStart = Object.keys(before.statusBySeat).filter((id) => before.statusBySeat[id] === 'SOLD');
  }
  return {
    tokens,
    performances: allPerformances,
    hot: performances.slice(0, HOT_PERFORMANCES),
    others: performances.slice(HOT_PERFORMANCES),
    soldAtStart,
  };
}

function tokenOf(data) {
  return data.tokens[(exec.vu.idInTest - 1) % data.tokens.length];
}

/** 매진 경쟁: 사용자 한 명이 인기 공연의 좌석을 한 번 예매할 때까지(또는 매진까지) 시도한다. */
export function rush(data) {
  const token = tokenOf(data);
  expect(send('GET', '/api/performances', 'GET /api/performances'), 'GET /api/performances', ['200']);
  const soldOut = {};
  let queuedFor = null; // 입장해 있는 공연. 결제 승인이 입장을 반납한다(R12)
  for (let attempt = 1; attempt <= 15; attempt++) {
    const candidates = data.hot.filter((id) => !soldOut[id]);
    if (candidates.length === 0) {
      if (queuedFor !== null) leaveQueue(token, queuedFor);
      rushSoldOut.add(1);
      rushAttempts.add(attempt - 1);
      return;
    }
    const perf = pick(candidates, 1)[0];
    if (queuedFor !== perf) {
      // 다른 공연으로 옮기면 앞 공연의 줄에서 나간다. 좌석 선택 화면에 들어가며 줄을 서는 것과 같다(R13).
      if (queuedFor !== null) leaveQueue(token, queuedFor);
      queuedFor = null;
      if (!enterQueue(token, perf, RUSH_QUEUE_WAIT_SECONDS)) continue;
      queuedFor = perf;
    }
    const detail = performanceDetail(perf);
    if (!expect(detail, 'GET /api/performances/{id}', ['200'])) continue;
    const free = availableSeatIds(detail);
    if (free.length === 0) {
      soldOut[perf] = true;
      continue;
    }
    const want = Math.random() < 0.5 ? 1 : 2;
    const hold = sendBatch([holdRequest(token, perf, pick(free, want))])[0];
    if (!expect(hold, 'POST /api/holds', ['201', '409 SEAT_ALREADY_HELD'])) return;
    if (hold.status === 409) {
      sleep(between(0.1, 0.4)); // 다른 사람이 먼저 잡았다: 좌석을 다시 고른다
      continue;
    }
    sleep(between(1, 2)); // 결제 정보를 입력하는 시간. 그동안 좌석은 HELD다
    const holdId = body(hold).id;
    if (SHARED) {
      // 스테이징은 토스 테스트 모드라 결제창을 거칠 수 없다. 선점까지만 재고 해제하고 줄에서 나간다(결정 0570의 6번).
      expect(release(token, holdId), 'DELETE /api/holds/{id}', ['204']);
      leaveQueue(token, perf);
      rushHeldOnly.add(1);
      rushAttempts.add(attempt);
      return;
    }
    const prepared = sendBatch([prepareRequest(token, holdId)])[0];
    if (!expect(prepared, 'POST /api/payments', ['201'])) return;
    const order = body(prepared);
    const paid = sendBatch([confirmRequest(token, order, fakePaymentKey(order))])[0];
    if (!expect(paid, 'POST /api/payments/confirm', ['201'])) return;
    if (Math.random() < 0.3) {
      // 응답을 받지 못했다고 여긴 클라이언트가 같은 주문 번호로 다시 보낸다(R5): 같은 201이어야 한다.
      const again = sendBatch([confirmRequest(token, order, fakePaymentKey(order))])[0];
      const same = check(again, { 'R5: 같은 주문 번호로 다시 보낸 결제 승인은 처음과 같은 201이다': (r) => r.status === 201 && r.body === paid.body }, { rule: 'R5' });
      if (!same) r5Mismatches.add(1);
    }
    const mine = myReservations(token);
    if (expect(mine, 'GET /api/reservations', ['200'])) {
      const reservationId = body(paid).reservation.id;
      if (!(body(mine) || []).some((r) => r.id === reservationId)) integrityViolations.add(1, { kind: 'reservation_missing' });
    }
    rushBooked.add(1);
    rushAttempts.add(attempt);
    rushBookedAt.add(Date.now() - exec.scenario.startTime);
    return;
  }
  if (queuedFor !== null) leaveQueue(token, queuedFor);
  rushAttempts.add(15);
}

/**
 * 선점·해제 반복: 공연 목록 → 상세 → 줄 서기 → 선점 → 선점 조회 → 해제 → 나가기. 좌석을 소모하지 않는다. 데우기(warmup)도 이것을 쓴다.
 * 줄 서기가 바로 입장하지 못하면(그 공연의 입장 인원이 찼다) 기다리지 않고 나간다(기록만).
 */
export function churn(data) {
  const token = tokenOf(data);
  if (exec.scenario.name === 'churn') {
    // 도착률 단계(1~4)를 이 반복의 요청에 태그로 붙인다. 단계마다 지연 시간을 따로 모은다.
    const stage = Math.min(CHURN_STAGES.length, Math.floor((Date.now() - exec.scenario.startTime) / (CHURN_STAGE_SECONDS * 1000)) + 1);
    exec.vu.metrics.tags.stage = String(stage);
  }
  expect(send('GET', '/api/performances', 'GET /api/performances'), 'GET /api/performances', ['200']);
  const perf = pick(data.others, 1)[0];
  const detail = performanceDetail(perf);
  if (!expect(detail, 'GET /api/performances/{id}', ['200'])) return;
  const free = availableSeatIds(detail);
  if (free.length === 0) return;
  if (!enterQueue(token, perf, 0)) return;
  const hold = sendBatch([holdRequest(token, perf, pick(free, Math.random() < 0.5 ? 1 : 2))])[0];
  if (expect(hold, 'POST /api/holds', ['201', '409 SEAT_ALREADY_HELD']) && hold.status === 201) {
    const holdId = body(hold).id;
    expect(getHold(token, holdId), 'GET /api/holds/{id}', ['200']);
    expect(release(token, holdId), 'DELETE /api/holds/{id}', ['204']);
  }
  leaveQueue(token, perf);
}

/** 끝난 뒤 정합성: 중복 판매, SOLD 좌석과 예매 좌석의 일치, 사용자별 4석 한도(R2). 스테이징이면 측정 밖의 판매는 빼거나 기록만 한다. */
export function teardown(data) {
  const { statusBySeat, failed } = seatStatuses(data.performances);
  if (failed) integrityViolations.add(1, { kind: 'audit_read_failed' });
  const soldAtStart = {};
  data.soldAtStart.forEach((id) => {
    soldAtStart[id] = true;
  });

  const reservedBy = {}; // 좌석 id → 예매 수
  for (let i = 0; i < data.tokens.length; i += 50) {
    const part = data.tokens.slice(i, i + 50);
    const responses = sendBatch(part.map((t) => ({
      method: 'GET', url: `${__ENV.BASE_URL}/api/reservations`,
      params: { headers: { Authorization: `Bearer ${t}` }, tags: { name: 'audit' } },
    })));
    responses.forEach((res) => {
      if (res.status !== 200) {
        integrityViolations.add(1, { kind: 'audit_read_failed' });
        return;
      }
      const perPerformance = {};
      body(res).forEach((r) => {
        perPerformance[r.performance.id] = (perPerformance[r.performance.id] || 0) + r.seats.length;
        r.seats.forEach((s) => {
          reservedBy[s.id] = (reservedBy[s.id] || 0) + 1;
        });
      });
      Object.keys(perPerformance).forEach((p) => {
        if (perPerformance[p] > 4) integrityViolations.add(1, { kind: 'over_limit' });
      });
    });
  }

  Object.keys(reservedBy).forEach((seatId) => {
    if (reservedBy[seatId] > 1) integrityViolations.add(reservedBy[seatId] - 1, { kind: 'double_sold' });
    if (statusBySeat[seatId] !== 'SOLD') integrityViolations.add(1, { kind: 'reserved_not_sold' });
  });
  Object.keys(statusBySeat).forEach((seatId) => {
    if (statusBySeat[seatId] === 'SOLD') {
      if (soldAtStart[seatId]) {
        soldBefore.add(1);
      } else if (reservedBy[seatId]) {
        auditedSeats.add(1);
      } else if (SHARED) {
        soldByOthers.add(1);
      } else {
        auditedSeats.add(1);
        integrityViolations.add(1, { kind: 'sold_without_reservation' });
      }
    }
    if (statusBySeat[seatId] === 'HELD') leftoverHolds.add(1);
  });
}

// ---------- 결과 파일 ----------

function metric(data, name) {
  return data.metrics[name] ? data.metrics[name].values : null;
}

function ms(v) {
  return v === undefined || v === null ? '-' : v.toFixed(1);
}

function count(data, name) {
  const m = metric(data, name);
  return m ? (m.count || 0) : 0;
}

/** 지연 시간 표의 한 줄. selector는 부분 지표의 태그 조건(예: 'name:POST /api/holds,phase:measure'). */
function latencyRow(data, label, selector, seconds) {
  const v = metric(data, `http_req_duration{${selector}}`);
  const reqs = metric(data, `http_reqs{${selector}}`);
  const n = reqs ? reqs.count : 0;
  const rate = seconds ? ` | ${(n / seconds).toFixed(0)}` : '';
  if (!v || n === 0) return `| ${label} | 0${seconds ? ' | 0' : ''} | - | - | - | - | - |`;
  return `| ${label} | ${n}${rate} | ${ms(v.med)} | ${ms(v['p(95)'])} | ${ms(v['p(99)'])} | ${ms(v.max)} | ${ms(v.avg)} |`;
}

function report(data) {
  const passed = Object.keys(data.metrics).every((k) => !data.metrics[k].thresholds
    || Object.keys(data.metrics[k].thresholds).every((t) => data.metrics[k].thresholds[t].ok));
  const reqs = metric(data, 'http_reqs');
  const lines = [];
  lines.push('# k6 전체 측정 결과');
  lines.push('');
  lines.push(`- 판정(정합성): ${passed ? '통과' : '실패'}`);
  lines.push(SHARED
    ? `- 대상: 스테이징(${__ENV.BASE_URL}). 네트워크 지연이 지연 시간에 더해지고, 측정 밖의 데이터가 있다`
    : '- 대상: 임시 환경(이 체크아웃의 백엔드와 임시 DB)');
  lines.push(`- 환경: ${__ENV.RUN_ENV || '-'}`);
  lines.push(`- k6: ${__ENV.K6_LABEL || '-'}`);
  lines.push(`- 시작: ${__ENV.RUN_STARTED || '-'}, 길이: ${(data.state.testRunDurationMs / 1000).toFixed(1)}초`);
  lines.push(`- 요청: ${reqs ? reqs.count : 0}건(초당 ${reqs ? reqs.rate.toFixed(1) : 0}건, setup·teardown 포함)`);
  lines.push('');
  lines.push('## 정합성');
  lines.push('');
  lines.push('| 항목 | 값 | 기준 |');
  lines.push('|---|---|---|');
  lines.push(`| 5xx·연결 실패 | ${count(data, 'server_errors')} | 0 |`);
  lines.push(`| 정해지지 않은 응답 | ${count(data, 'unexpected_responses')} | 0 |`);
  lines.push(`| 끝난 뒤 불일치(중복 판매, SOLD·예매 불일치, 4석 초과) | ${count(data, 'integrity_violations')} | 0 |`);
  lines.push(`| 같은 주문 번호 재승인의 응답 불일치(R5) | ${count(data, 'r5_retry_mismatches')} | 0 |`);
  lines.push(`| 확인한 SOLD 좌석 | ${count(data, 'audited_sold_seats')} | - |`);
  if (SHARED) {
    lines.push(`| 측정 전부터 SOLD였던 좌석(확인에서 뺌) | ${count(data, 'sold_before_run')} | 기록만 |`);
    lines.push(`| 측정 중 이 측정 밖에서 SOLD가 된 좌석 | ${count(data, 'sold_by_others')} | 기록만 |`);
  }
  lines.push(`| 끝난 뒤 HELD로 남은 좌석 | ${count(data, 'leftover_held_seats')} | 기록만 |`);
  lines.push('');
  lines.push('## rush(매진 경쟁)');
  lines.push('');
  const at = metric(data, 'rush_booked_at');
  const attempts = metric(data, 'rush_attempts');
  lines.push(SHARED
    ? `- 사용자 ${RUSH_USERS}명, 인기 공연 ${HOT_PERFORMANCES}개. 결제하지 않고 선점·해제까지 ${count(data, 'rush_held_only')}명(스테이징은 토스 테스트 모드라 결제창을 거칠 수 없다, 결정 0570의 6번)`
    : `- 사용자 ${RUSH_USERS}명, 인기 공연 ${HOT_PERFORMANCES}개. 예매 성공 ${count(data, 'rush_booked')}명, 매진으로 포기 ${count(data, 'rush_sold_out')}명`);
  lines.push(`- 예매가 끝난 시각(시작부터): 중앙값 ${at ? (at.med / 1000).toFixed(1) : '-'}초, 마지막 ${at ? (at.max / 1000).toFixed(1) : '-'}초`);
  lines.push(`- 사용자당 시도: 평균 ${attempts ? attempts.avg.toFixed(1) : '-'}회, 최대 ${attempts ? attempts.max : '-'}회`);
  lines.push(`- 대기열(R12·R13): 바로 입장하지 못한 줄 서기 ${count(data, 'queue_waits')}회, 기다리다 나간 사용자 ${count(data, 'queue_gave_up')}명(churn 포함, 기록만). `
    + '입장 인원이 작은 공연은 측정 대상에서 뺐다(결정 0622)');
  lines.push('');
  lines.push('## churn(선점·해제 반복)');
  lines.push('');
  lines.push(`- 도착률을 ${CHURN_STAGE_SECONDS}초마다 올린다(초당 50 → ${CHURN_STAGES.join(' → ')}회). 한 회는 요청 7개(목록, 상세, 줄 서기, 선점, 선점 조회, 해제, 나가기. 선점이 409면 5개)`);
  lines.push(`- 가상 사용자(최대 ${CHURN_MAX_VUS}명)가 모자라 버린 반복: ${count(data, 'dropped_iterations')}회(데우기 포함). 0이 아니면 그 단계의 도착률을 내지 못한 것이다`);
  lines.push('');
  lines.push('| 단계(끝의 도착률) | 요청 수 | 초당 요청 | 중앙값 | p95 | p99 | 최대 | 평균 |');
  lines.push('|---|---|---|---|---|---|---|---|');
  CHURN_STAGES.forEach((target, i) => {
    const from = i === 0 ? 50 : CHURN_STAGES[i - 1];
    const label = from === target ? `${i + 1}(초당 ${target}회 유지)` : `${i + 1}(초당 ${from} → ${target}회)`;
    lines.push(latencyRow(data, label, `scenario:churn,stage:${i + 1}`, CHURN_STAGE_SECONDS));
  });
  lines.push('');
  lines.push('## 지연 시간(ms, 기록만)');
  lines.push('');
  lines.push('측정 구간(rush, churn)만 모았다. 데우기와 setup·teardown(계정 만들기, 끝난 뒤 확인)은 넣지 않았다. 가입만 setup에서 잰 값이다.');
  lines.push('');
  lines.push('| 대상 | 요청 수 | 중앙값 | p95 | p99 | 최대 | 평균 |');
  lines.push('|---|---|---|---|---|---|---|');
  lines.push(latencyRow(data, '측정 구간 전체', 'phase:measure'));
  lines.push(latencyRow(data, 'rush 전체', 'scenario:rush'));
  lines.push(latencyRow(data, 'churn 전체', 'scenario:churn'));
  ENDPOINTS.forEach((name) => lines.push(latencyRow(data, name, `name:${name},phase:measure`)));
  ['rush', 'churn'].forEach((sc) => ['201', '409'].forEach((st) => {
    lines.push(latencyRow(data, `POST /api/holds → ${st}(${sc})`, `name:POST /api/holds,scenario:${sc},status:${st}`));
  }));
  lines.push(latencyRow(data, 'POST /api/auth/signup(setup, 20건씩 동시)', 'name:POST /api/auth/signup'));
  lines.push('');
  return lines.join('\n');
}

export function handleSummary(data) {
  const text = report(data);
  const dir = __ENV.RESULTS_DIR;
  const out = { stdout: `${text}\n` };
  if (dir) {
    out[`${dir}/full-report.md`] = `${text}\n`;
    out[`${dir}/full-summary.json`] = JSON.stringify(data, null, 2);
  }
  return out;
}
