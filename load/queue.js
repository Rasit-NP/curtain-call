// 대기열 효과 측정(수동, ./scripts/verify.sh load-queue → load/run.sh queue). Issue #159, 결정 0640(사람이 정한 계획)·0643(도구).
//
// 같은 날의 두 회차(입장 인원이 큰 회차 하나, 작은 회차 하나)에 가상 사용자를 USERS명씩 1초 안에 몰아넣고 화면과 같은 순서로 움직인다:
// 줄 서기 → 기다리면 3초마다 순서 확인 → 입장하면 공연 상세 → 1~2석 선점(먼저 잡혔으면 다시 고름) → 결제 대신 1~3초(평균 2초) → 해제 → 나가기.
// 결제는 하지 않는다(스테이징은 토스 테스트 모드라 결제창을 거칠 수 없다, 결정 0570의 6번). 큰 회차를 먼저, 작은 회차를 그다음에 잰다.
//
// 가상 사용자 하나(k6 VU 하나)가 한 회차의 사용자 모두를 흉내 낸다. 할 일이 온 사용자들의 요청을 http.batch로 함께 보내(요청마다 연결을 따로 연다)
// 동시에 몰리는 것은 그대로 만들고, 모든 사용자의 입장·나가기 시각을 한곳에서 알아 '입장해 있는 사람 수'와 '자리 넘김 시간'을 잰다.
// - 입장 시각은 ADMITTED 응답을 받은 때(서버가 입장시킨 때보다 늦다), 나간 시각은 나가기를 보내기 직전이다. 서버는 나가기를 처리한 뒤에야 다음 사람을 들이므로
//   이 두 시각으로 센 '입장해 있는 사람 수'는 실제보다 크게 나오지 않는다. 그래서 이 수가 입장 인원을 넘으면 서버가 넘긴 것이다(입장 인원 초과).
// - 입장 인원은 API에 나오지 않는다(spec 5장). 그래서 측정 전(setup)에 두 회차 모두 사용자를 한 명씩 차례로 줄 세워 몇 번째에서 기다리게 되는지 보고
//   (그 앞까지 입장한 수 = 입장 인원, 결정 0622와 같은 방법) 모두 내보낸다. 한 명씩 보내므로 몰려들 때의 서버 실수가 끼지 않고,
//   측정 중 입장해 있는 사람 수를 그 값과 견주므로 몰려드는 첫 순간의 넘침도 잡는다. 큰 회차는 측정에 쓸 USERS명으로 본다(새 계정 없음).
//   USERS명이 모두 바로 입장하면(입장 인원이 USERS 이상) 넘칠 수 없어 보지 않는다.
// - 스테이징에 측정 밖의 사람이 이미 입장해 있으면 입장 인원을 작게 보아 초과로 잘못 알릴 수 있다(놓치는 쪽이 아니다).
//
// 판정(임계값)은 정확성만 둔다: 5xx·연결 실패, 정해지지 않은 응답, 입장 인원 초과, 같은 좌석을 두 사용자가 잡음(R1), 끝까지 입장하지 못한 사용자, 두 회차를 끝까지 잼.
// 지연 시간·기다린 시간·거절 비율은 기록만 한다(load/results/queue-report.md, queue-summary.json). 해석은 docs/load-testing.md '대기열 효과'.
// 측정이 남긴 가상 사용자(가입)는 지우지 않는다(결정 0561). 좌석은 모두 해제하고 줄에서도 나간다.

import { sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

import {
  body, checkQueueRequest, code, enterQueueRequest, holdRequest, leaveQueueRequest, req, auth, send, sendBatch, signUpAll, tally,
} from './lib/api.js';

const USERS = 60; // 회차마다 몰아넣는 사용자 수(결정 0640)
const PROBE_USERS = 3; // 입장 인원이 작은 회차를 가려내려고 차례로 줄 세워 보는 사용자 수
const CHECK_SECONDS = 3; // 기다리는 사람의 순서 확인 간격(spec 7.13)
const PAY_SECONDS = [1, 3]; // 결제 대신 머무는 시간(초, 이 사이 무작위, 평균 2초). 모두 같으면 자리 넘김 시간이 한 값으로 굳는다
const HOLD_TRIES = 5; // 먼저 잡혀 다시 고르는 최대 횟수
const MIN_SEATS = 20; // 고를 회차의 최소 빈 좌석 수
const START_MARGIN_MS = 2 * 60 * 60 * 1000; // 측정 중에 시작하지 않을 만큼 늦은 회차만 고른다(2시간 뒤부터)
const ERROR_LIMIT = 5; // 한 사용자의 줄 서기·순서 확인이 연달아 이만큼 실패하면 포기하고 나가게 한다
const PHASE_LIMIT_MS = 12 * 60 * 1000; // 한 회차의 상한. 넘으면 남은 사용자는 끝까지 입장하지 못한 것으로 센다
const PHASES = ['large', 'small'];

const unexpected = new Counter('unexpected_responses');
const overCapacity = new Counter('queue_over_capacity');
const doubleHolds = new Counter('double_holds');
const neverAdmitted = new Counter('never_admitted');
const admittedNow = new Trend('admitted_now'); // 입장해 있는 사람 수가 바뀔 때마다(max가 최대 동시 입장)
const queueWait = new Trend('queue_wait', true); // 줄 선 뒤 입장까지
const handoff = new Trend('queue_handoff', true); // 자리가 난 뒤(앞사람이 나가기를 보낸 때) 다음 사람이 입장하기까지(기다리다 입장한 사람만)
const firstAhead = new Trend('first_ahead'); // 처음 줄 서서 기다리게 된 사람이 받은 내 앞 사람 수
const immediate = new Counter('admitted_at_once'); // 줄 서기에서 바로 입장한 수
const holdsOk = new Counter('holds_ok');
const holdsTaken = new Counter('holds_taken'); // 409 SEAT_ALREADY_HELD
const gaveUp = new Counter('hold_gave_up'); // 다시 골라도 빈 좌석을 잡지 못하고 나감
const phaseDuration = new Trend('phase_duration', true);
const phasesCompleted = new Counter('phases_completed'); // 끝까지 잰 회차 수. 중간에 예외로 멈추면 모자라 실패한다

const ENDPOINTS = [
  'POST /api/performances/{id}/queue', 'GET /api/performances/{id}/queue', 'DELETE /api/performances/{id}/queue',
  'GET /api/performances/{id}', 'POST /api/holds', 'DELETE /api/holds/{id}',
];
const recordOnly = {};
PHASES.forEach((phase) => {
  ['admitted_now', 'queue_wait', 'queue_handoff', 'first_ahead', 'phase_duration'].forEach((m) => {
    recordOnly[`${m}{phase:${phase}}`] = ['max>=0'];
  });
  ['admitted_at_once', 'holds_ok', 'holds_taken', 'hold_gave_up', 'never_admitted', 'queue_over_capacity'].forEach((m) => {
    recordOnly[`${m}{phase:${phase}}`] = ['count>=0'];
  });
  ENDPOINTS.forEach((name) => {
    recordOnly[`http_req_duration{name:${name},phase:${phase}}`] = ['max>=0'];
    recordOnly[`http_reqs{name:${name},phase:${phase}}`] = ['count>=0'];
  });
});

export const options = {
  scenarios: {
    crowd: { executor: 'per-vu-iterations', vus: 1, iterations: 1, maxDuration: '30m', gracefulStop: '0s' },
  },
  batch: USERS + 10,
  batchPerHost: USERS + 10,
  setupTimeout: '5m',
  thresholds: Object.assign({
    server_errors: ['count==0'],
    unexpected_responses: ['count==0'],
    queue_over_capacity: ['count==0'],
    double_holds: ['count==0'],
    never_admitted: ['count==0'],
    // 측정이 중간에 멈추면 위 숫자들이 0인 채로 끝나므로, 두 회차를 끝까지 쟀는지도 판정한다(load/CLAUDE.md '라운드가 돌지 않아도 실패한다').
    phases_completed: [`count==${PHASES.length}`],
  }, recordOnly),
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

let loggedUnexpected = 0;

/** 허용한 응답이 아니면 센다. allowed는 '200'처럼 상태(2xx), 또는 '409 SEAT_ALREADY_HELD'처럼 '상태 code'(4xx·5xx). */
function expect(res, endpoint, allowed, phase) {
  const key = res.status >= 400 ? `${res.status} ${code(res)}` : String(res.status);
  if (allowed.indexOf(key) >= 0) return true;
  unexpected.add(1, { endpoint, response: key, phase: phase || '-' });
  if (loggedUnexpected < 5) {
    loggedUnexpected += 1;
    console.error(`정해지지 않은 응답: ${endpoint} → ${key} ${String(res.body).slice(0, 200)}`);
  }
  return false;
}

/** 요청에 회차 구분(phase) 태그를 더한다. 지연 시간을 회차마다 따로 모은다. */
function tagged(request, phase) {
  request.params.tags = Object.assign({}, request.params.tags, { phase });
  return request;
}

/** 한국 날짜(UTC+9). 작품 화면의 날짜 묶음과 같다. */
function koreaDay(startsAt) {
  return new Date(Date.parse(startsAt) + 9 * 60 * 60 * 1000).toISOString().slice(0, 10);
}

/**
 * 사용자들을 차례로 줄 세워 바로 입장한 수를 센다. 누군가 기다리면 거기서 멈춘다. 본 뒤 모두 나간다.
 * 줄 서기가 실패해 멈출 때도 먼저 나가게 한다(이미 입장한 사람이 5분 동안 자리를 차지하지 않게).
 */
function probe(tokens, performanceId) {
  let admitted = 0;
  let waited = false;
  try {
    for (const token of tokens) {
      const res = sendBatch([enterQueueRequest(token, performanceId)])[0];
      if (!expect(res, 'POST /api/performances/{id}/queue', ['200'], 'setup')) throw new Error(`측정 전 줄 세워 보기: 공연 ${performanceId}에 줄을 서지 못했다`);
      if (body(res).status !== 'ADMITTED') {
        waited = true;
        break;
      }
      admitted += 1;
    }
  } finally {
    leaveAll(tokens, performanceId);
  }
  return { admitted, waited };
}

const LEAVE_TRIES = 3; // 측정 전 줄 세워 보기의 나가기를 보내는 최대 횟수(1초 간격)

/**
 * 줄 세워 본 사용자들을 모두 내보낸다. 나가기는 여러 번 보내도 결과가 같으므로(spec 6.17, 줄에 없어도 204) 실패한 사람에게만 1초 간격으로 다시 보낸다.
 * 세 번 보내도 나가지 못한 사람이 있으면 측정을 시작하지 않고 멈춘다. 남은 사람이 자리를 차지한 채 재면 기다림·자리 넘김이 말없이 틀어지기 때문이다.
 */
function leaveAll(tokens, performanceId) {
  let pending = tokens;
  let failures = [];
  for (let attempt = 1; attempt <= LEAVE_TRIES && pending.length > 0; attempt++) {
    if (attempt > 1) sleep(1);
    const responses = sendBatch(pending.map((t) => leaveQueueRequest(t, performanceId)));
    failures = responses.filter((res) => res.status !== 204);
    pending = pending.filter((_, i) => responses[i].status !== 204);
  }
  if (pending.length === 0) return;
  failures.forEach((res) => expect(res, 'DELETE /api/performances/{id}/queue', ['204'], 'setup'));
  throw new Error(`측정 전 줄 세워 보기: 공연 ${performanceId}의 나가기가 ${LEAVE_TRIES}번 실패했다(사용자 ${pending.length}명, ${tally(failures)}). `
    + '남은 입장은 5분 뒤 끝나므로 그 뒤 다시 잰다.');
}

export function setup() {
  // 측정마다 다른 표지(시작 시각, 초 단위 36진수 6자): 아이디 'q' + 표지 + 순번 3자리, 닉네임 '대기' + 표지 + 순번 36진수 2자(가입 규칙 4~20자, 2~10자).
  const tag = Math.floor(Date.now() / 1000).toString(36).slice(-6);
  const total = USERS * PHASES.length + PROBE_USERS;
  const tokens = signUpAll(
    Array.from({ length: total }, (_, i) => ({ username: `q${tag}${String(i).padStart(3, '0')}`, nickname: `대기${tag}${i.toString(36).padStart(2, '0')}` })), 20);
  const probeTokens = tokens.splice(USERS * PHASES.length, PROBE_USERS);

  const worksRes = send('GET', '/api/works', 'setup');
  if (worksRes.status !== 200) throw new Error(`작품 목록을 읽지 못했다: ${worksRes.status}`);
  const candidates = [];
  body(worksRes).forEach((work) => work.performances.forEach((p) => {
    if (Date.parse(p.startsAt) > Date.now() + START_MARGIN_MS && p.remainingSeats >= MIN_SEATS) {
      candidates.push({ id: p.id, workId: work.id, day: koreaDay(p.startsAt), startsAt: p.startsAt, seats: p.remainingSeats });
    }
  }));
  candidates.sort((a, b) => Date.parse(a.startsAt) - Date.parse(b.startsAt));

  // 작은 회차: 사용자 셋을 차례로 줄 세워 한 명 이상 입장하고 누군가 기다리는 회차(아무도 입장하지 못하면 측정 밖의 사람이 자리를 채운 것이라 입장 인원을 알 수 없다).
  // 큰 회차: 그 작은 회차와 같은 날 다른 작품의 회차 중 셋이 모두 바로 입장하는 회차. 그날 짝이 없으면 다음 작은 회차 후보로 넘어간다.
  let small = null;
  let large = null;
  for (const c of candidates) {
    const seen = probe(probeTokens, c.id);
    if (!seen.waited || seen.admitted === 0) continue;
    large = null;
    for (const other of candidates.filter((x) => x.day === c.day && x.workId !== c.workId)) {
      if (!probe(probeTokens, other.id).waited) {
        large = Object.assign({}, other);
        break;
      }
    }
    if (large !== null) {
      small = Object.assign({ capacity: seen.admitted }, c);
      break;
    }
  }
  if (small === null) throw new Error(`같은 날 줄이 생기는 회차와 생기지 않는 다른 작품의 회차 짝이 없다(후보 ${candidates.length}개, 사용자 ${PROBE_USERS}명으로 줄 세워 봄)`);
  const phaseTokens = { large: tokens.slice(0, USERS), small: tokens.slice(USERS, USERS * 2) };
  // 큰 회차의 입장 인원도 측정 전에 따로 본다: 측정에 쓸 사용자를 한 명씩 줄 세워 몇 번째에서 기다리는지 보고 모두 내보낸다.
  // 모두 바로 입장하면 입장 인원이 USERS 이상이라 넘칠 수 없어 보지 않는다(null). 첫 사람부터 기다리면 측정 밖의 사람이 채운 것이라 멈춘다.
  const seenLarge = probe(phaseTokens.large, large.id);
  if (seenLarge.waited && seenLarge.admitted === 0) throw new Error(`측정 전 줄 세워 보기: 큰 회차(공연 ${large.id})에 아무도 입장하지 못했다(측정 밖의 사람이 자리를 채움)`);
  large.capacity = seenLarge.waited ? seenLarge.admitted : null;
  return { small, large, tokens: phaseTokens };
}

function pick(list, n) {
  const copy = list.slice();
  const out = [];
  while (out.length < n && copy.length > 0) out.push(copy.splice(Math.floor(Math.random() * copy.length), 1)[0]);
  return out;
}

/**
 * 한 회차에 사용자들을 몰아넣고 끝까지 돌린다. 사용자마다 상태(join → wait → detail → hold → release → leave → done)와 다음 할 일 시각을 두고,
 * 할 일이 온 사용자들의 요청을 한 번에 보낸다.
 */
function runPhase(phase, performance, tokens) {
  const started = Date.now();
  // 사용자는 1초 안에 무작위로 도착한다(결정 0640). 그래서 기다리는 사람들의 3초 확인도 서로 다른 때에 온다.
  const users = tokens.map((token) => {
    const arrival = started + Math.random() * 1000;
    // joinedAt은 줄 서기를 실제로 보낸 때다(도착 예정 시각이 아니다. batch가 늦게 나가도 기다림에 세지 않는다).
    return { token, state: 'join', next: arrival, joinedAt: null, admittedAt: null, waited: false, tries: 0, errors: 0, abandoned: false, holdId: null, seats: [], free: [] };
  });
  let inside = 0; // 지금 입장해 있는 사람 수(입장 응답을 받은 뒤 ~ 나가기를 보내기 전)
  const capacity = performance.capacity; // setup에서 한 명씩 줄 세워 본 입장 인원. null이면 사용자가 모두 바로 입장해 넘칠 수 없다
  const freedAt = []; // 나가기를 보낸 시각(먼저 난 자리부터). 기다리던 사람이 입장할 때마다 가장 먼저 난 자리를 쓴다
  const heldSeats = {}; // 좌석 id → 잡은 사용자(R1: 두 사용자가 함께 잡으면 안 된다)
  const t = (r) => tagged(r, phase);
  const pid = performance.id;

  while (users.some((u) => u.state !== 'done')) {
    const now = Date.now();
    if (now - started > PHASE_LIMIT_MS) break;
    const due = users.filter((u) => u.state !== 'done' && u.next <= now);
    if (due.length === 0) {
      const soonest = Math.min(...users.filter((u) => u.state !== 'done').map((u) => u.next));
      sleep(Math.max(0.01, Math.min(0.2, (soonest - now) / 1000)));
      continue;
    }
    const requests = due.map((u) => {
      switch (u.state) {
        case 'join':
          if (u.joinedAt === null) u.joinedAt = Date.now();
          return t(enterQueueRequest(u.token, pid));
        case 'wait': return t(checkQueueRequest(u.token, pid));
        case 'detail': return t(req('GET', `/api/performances/${pid}`, 'GET /api/performances/{id}'));
        case 'hold': return t(holdRequest(u.token, pid, u.seats));
        case 'release': return t(req('DELETE', `/api/holds/${u.holdId}`, 'DELETE /api/holds/{id}', undefined, auth(u.token)));
        default: {
          // leave: 나가기를 보내기 직전에 '입장해 있는 사람'에서 뺀다. 서버는 이것을 처리한 뒤에야 다음 사람을 들인다.
          inside -= 1;
          freedAt.push(Date.now());
          admittedNow.add(inside, { phase });
          return t(leaveQueueRequest(u.token, pid));
        }
      }
    });
    const responses = sendBatch(requests);
    const at = Date.now();
    due.forEach((u, i) => {
      const res = responses[i];
      switch (u.state) {
        case 'join':
        case 'wait': {
          const endpoint = u.state === 'join' ? 'POST /api/performances/{id}/queue' : 'GET /api/performances/{id}/queue';
          if (!expect(res, endpoint, ['200'], phase)) {
            // 오류는 정해지지 않은 응답으로 세어 판정이 실패로 나온다. 그래도 회차를 끝까지 돌리려고 화면처럼 이어 간다:
            // 순서 확인이 404(줄에서 빠짐)면 곧바로 다시 줄을 서고('다시 줄 서기'), 그 밖에는 3초 뒤 같은 요청을 다시 보낸다.
            // 연달아 ERROR_LIMIT번 실패하면 그 사용자는 포기하고 나가게 한다(끝까지 입장하지 못한 사용자로 센다). 상한 12분을 헛돌지 않게 한다.
            u.errors += 1;
            if (u.errors >= ERROR_LIMIT) {
              u.abandoned = true;
              u.state = 'done';
              return;
            }
            if (u.state === 'wait' && res.status === 404) {
              u.state = 'join';
              u.next = at;
              return;
            }
            u.next = at + CHECK_SECONDS * 1000;
            return;
          }
          u.errors = 0;
          const status = body(res);
          if (u.state === 'join' && status.status === 'WAITING') firstAhead.add(status.ahead, { phase });
          if (status.status === 'ADMITTED') {
            if (u.state === 'join') {
              immediate.add(1, { phase });
              // 아무도 기다리지 않을 때 난 자리를 바로 들어온 사람이 채웠다. 그 자리의 시각을 지워, 뒤에 기다리다 입장한 사람의 자리 넘김을 오래된 시각부터 재지 않게 한다.
              if (freedAt.length > 0) freedAt.shift();
            } else if (freedAt.length > 0) {
              handoff.add(at - freedAt.shift(), { phase });
            }
            u.admittedAt = at;
            queueWait.add(at - u.joinedAt, { phase });
            inside += 1;
            admittedNow.add(inside, { phase });
            if (capacity !== null && inside > capacity) overCapacity.add(1, { phase });
            u.state = 'detail';
            u.next = at;
            return;
          }
          u.waited = true;
          u.state = 'wait';
          u.next = at + CHECK_SECONDS * 1000;
          return;
        }
        case 'detail': {
          if (!expect(res, 'GET /api/performances/{id}', ['200'], phase)) {
            u.state = 'leave';
            u.next = at;
            return;
          }
          u.free = (body(res).seats || []).filter((s) => s.status === 'AVAILABLE').map((s) => s.id);
          u.seats = pick(u.free, Math.random() < 0.5 ? 1 : 2);
          u.state = u.seats.length === 0 ? 'leave' : 'hold';
          if (u.seats.length === 0) gaveUp.add(1, { phase });
          u.next = at;
          return;
        }
        case 'hold': {
          if (!expect(res, 'POST /api/holds', ['201', '409 SEAT_ALREADY_HELD'], phase)) {
            u.state = 'leave';
            u.next = at;
            return;
          }
          if (res.status === 409) {
            holdsTaken.add(1, { phase });
            u.tries += 1;
            if (u.tries >= HOLD_TRIES) {
              gaveUp.add(1, { phase });
              u.state = 'leave';
              u.next = at;
              return;
            }
            u.state = 'detail'; // 다른 사람이 먼저 잡았다: 좌석을 다시 본다
            u.next = at + 100 + Math.random() * 300;
            return;
          }
          holdsOk.add(1, { phase });
          const hold = body(res);
          u.holdId = hold.id;
          (hold.seats || []).forEach((s) => {
            if (heldSeats[s.id] !== undefined) doubleHolds.add(1, { phase });
            heldSeats[s.id] = u;
          });
          u.state = 'release';
          u.next = at + (PAY_SECONDS[0] + Math.random() * (PAY_SECONDS[1] - PAY_SECONDS[0])) * 1000;
          return;
        }
        case 'release': {
          expect(res, 'DELETE /api/holds/{id}', ['204'], phase);
          Object.keys(heldSeats).forEach((id) => {
            if (heldSeats[id] === u) delete heldSeats[id];
          });
          u.state = 'leave';
          u.next = at;
          return;
        }
        default:
          expect(res, 'DELETE /api/performances/{id}/queue', ['204'], phase);
          u.state = 'done';
      }
    });
  }

  users.filter((u) => u.admittedAt === null).forEach(() => neverAdmitted.add(1, { phase }));
  // 상한을 넘겨 끝나지 못했거나 오류로 포기한 사용자가 있으면 좌석·자리를 남기지 않게 정리한다.
  const leftovers = users.filter((u) => u.state !== 'done' || u.abandoned);
  sendBatch(leftovers.filter((u) => u.holdId !== null && u.state === 'release')
    .map((u) => req('DELETE', `/api/holds/${u.holdId}`, 'cleanup', undefined, auth(u.token))));
  sendBatch(leftovers.map((u) => req('DELETE', `/api/performances/${pid}/queue`, 'cleanup', undefined, auth(u.token))));
  phaseDuration.add(Date.now() - started, { phase });
  phasesCompleted.add(1, { phase });
}

export default function (data) {
  PHASES.forEach((phase) => runPhase(phase, data[phase], data.tokens[phase]));
}

// ---------- 결과 파일 ----------

function values(data, name) {
  return data.metrics[name] ? data.metrics[name].values : null;
}

function count(data, name) {
  const v = values(data, name);
  return v ? (v.count || 0) : 0;
}

function num(v, digits) {
  return v === undefined || v === null ? '-' : Number(v).toFixed(digits === undefined ? 1 : digits);
}

function seconds(ms) {
  return ms === undefined || ms === null ? '-' : (ms / 1000).toFixed(1);
}

function report(data) {
  const passed = Object.keys(data.metrics).every((k) => !data.metrics[k].thresholds
    || Object.keys(data.metrics[k].thresholds).every((th) => data.metrics[k].thresholds[th].ok));
  const setupData = data.setup_data || {};
  const label = { large: '입장 인원이 큰 회차', small: '입장 인원이 작은 회차' };
  const lines = [];
  lines.push('# k6 대기열 효과 측정 결과');
  lines.push('');
  lines.push(`- 판정(정확성): ${passed ? '통과' : '실패'}`);
  lines.push(__ENV.TARGET === 'staging'
    ? `- 대상: 스테이징(${__ENV.BASE_URL}). 측정 도구에서 서버까지의 네트워크 지연이 지연 시간에 더해진다`
    : '- 대상: 임시 환경(이 체크아웃의 백엔드와 임시 DB·Redis)');
  lines.push(`- 환경: ${__ENV.RUN_ENV || '-'}, k6: ${__ENV.K6_LABEL || '-'}, 시작: ${__ENV.RUN_STARTED || '-'}`);
  lines.push(`- 회차마다 사용자 ${USERS}명이 1초 안에 줄을 섬. 기다리면 ${CHECK_SECONDS}초마다 순서 확인, 입장하면 1~2석 선점 → ${PAY_SECONDS[0]}~${PAY_SECONDS[1]}초 → 해제 → 나가기(결제하지 않음)`);
  PHASES.forEach((phase) => {
    const p = setupData[phase];
    if (!p) return;
    const probed = phase === 'small' ? PROBE_USERS : USERS;
    const seen = p.capacity === null ? `${probed}명이 모두 바로 입장(입장 인원 ${probed}명 이상, 넘칠 수 없어 보지 않음)` : `입장 인원 ${p.capacity}`;
    lines.push(`- ${label[phase]}: 공연 ${p.id}(${p.startsAt}, 빈 좌석 ${p.seats}석), 측정 전 사용자 ${probed}명을 한 명씩 줄 세워 본 ${seen}`);
  });
  lines.push('');
  lines.push('## 정확성');
  lines.push('');
  lines.push('| 항목 | 값 | 기준 |');
  lines.push('|---|---|---|');
  lines.push(`| 5xx·연결 실패 | ${count(data, 'server_errors')} | 0 |`);
  lines.push(`| 정해지지 않은 응답 | ${count(data, 'unexpected_responses')} | 0 |`);
  lines.push(`| 입장 인원 초과(입장해 있는 사람 수가 입장 인원을 넘음) | ${count(data, 'queue_over_capacity')} | 0 |`);
  lines.push(`| 같은 좌석을 두 사용자가 잡음(R1) | ${count(data, 'double_holds')} | 0 |`);
  lines.push(`| 끝까지 입장하지 못한 사용자 | ${count(data, 'never_admitted')} | 0 |`);
  lines.push(`| 끝까지 잰 회차 | ${count(data, 'phases_completed')} | ${PHASES.length} |`);
  lines.push('');
  lines.push('## 회차별(기록만)');
  lines.push('');
  lines.push(`| 항목 | ${label.large} | ${label.small} |`);
  lines.push('|---|---|---|');
  const row = (name, f) => lines.push(`| ${name} | ${PHASES.map((ph) => f(ph)).join(' | ')} |`);
  const tv = (ph, m) => values(data, `${m}{phase:${ph}}`);
  const cv = (ph, m) => count(data, `${m}{phase:${ph}}`);
  row('입장 인원 초과', (ph) => cv(ph, 'queue_over_capacity'));
  row('도착하며 바로 입장', (ph) => cv(ph, 'admitted_at_once'));
  row('최대 동시 입장', (ph) => num((tv(ph, 'admitted_now') || {}).max, 0));
  // 아무도 기다리지 않았으면 기다림에 관한 줄은 '-'다.
  const waitedIn = (ph) => cv(ph, 'admitted_at_once') < USERS;
  row('기다리게 된 사람이 처음 받은 내 앞 사람 수(최대)', (ph) => (waitedIn(ph) ? num((tv(ph, 'first_ahead') || {}).max, 0) : '-'));
  row('줄 선 뒤 입장까지 중앙값 / p95 / 최대(초)', (ph) => {
    const v = tv(ph, 'queue_wait') || {};
    return `${seconds(v.med)} / ${seconds(v['p(95)'])} / ${seconds(v.max)}`;
  });
  row('자리 넘김(자리가 난 뒤 다음 사람 입장까지) 중앙값 / p95 / 최대(초)', (ph) => {
    const v = tv(ph, 'queue_handoff');
    return v && waitedIn(ph) ? `${seconds(v.med)} / ${seconds(v['p(95)'])} / ${seconds(v.max)}` : '-';
  });
  row('선점 성공(201)', (ph) => cv(ph, 'holds_ok'));
  row('선점이 이미 잡힌 좌석으로 거절(409)', (ph) => {
    const ok = cv(ph, 'holds_ok');
    const taken = cv(ph, 'holds_taken');
    return `${taken}(시도의 ${ok + taken === 0 ? '-' : num((100 * taken) / (ok + taken), 0)}%)`;
  });
  row('빈 좌석을 잡지 못하고 나감', (ph) => cv(ph, 'hold_gave_up'));
  row('회차 전체 걸린 시간(초)', (ph) => seconds((tv(ph, 'phase_duration') || {}).max));
  lines.push('');
  lines.push('## 지연 시간(ms, 기록만)');
  lines.push('');
  lines.push('| 대상 | 회차 | 요청 수 | 중앙값 | p95 | p99 | 최대 |');
  lines.push('|---|---|---|---|---|---|---|');
  ENDPOINTS.forEach((name) => PHASES.forEach((ph) => {
    const v = values(data, `http_req_duration{name:${name},phase:${ph}}`);
    const n = count(data, `http_reqs{name:${name},phase:${ph}}`);
    lines.push(`| ${name} | ${label[ph]} | ${n} | ${v && n ? num(v.med) : '-'} | ${v && n ? num(v['p(95)']) : '-'} | ${v && n ? num(v['p(99)']) : '-'} | ${v && n ? num(v.max) : '-'} |`);
  }));
  lines.push('');
  return lines.join('\n');
}

export function handleSummary(data) {
  const text = report(data);
  const dir = __ENV.RESULTS_DIR;
  const out = { stdout: `${text}\n` };
  if (dir) {
    out[`${dir}/queue-report.md`] = `${text}\n`;
    out[`${dir}/queue-summary.json`] = JSON.stringify(data, null, 2);
  }
  return out;
}
