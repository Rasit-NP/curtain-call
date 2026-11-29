// 동시성 정확성 검사(PR마다, ./scripts/verify.sh load → load/run.sh check). Issue #91, 결정 0310·0311.
//
// 실제 HTTP 서버(톰캣 스레드, DB 연결 풀)에 같은 자원을 노리는 요청을 동시에 보내 규칙이 지켜지는지 본다.
// 판정은 정확성만 한다. 지연 시간은 끝의 요약에 기록만 하고 통과 기준으로 쓰지 않는다(공용 러너의 지연 시간은 흔들린다).
//
// - R1: 서로 다른 사용자 20명이 한 좌석을 동시에 선점하면 201은 1건, 나머지는 409 SEAT_ALREADY_HELD. 같은 두 좌석을 반대 순서로 담은 묶음도 본다.
// - R5: 같은 사용자가 같은 멱등 키로 결제 10건을 동시에 보내면 모두 같은 201이고 예매는 1건.
// - R8: 같은 아이디, 또는 대소문자·NFC/NFD만 다른 같은 닉네임으로 가입 10건이 동시에 오면 201은 1건, 나머지는 409 USERNAME_TAKEN·NICKNAME_TAKEN.
// - R9: 같은 사용자가 예매 1건의 취소 10건을 동시에 보내면 모두 204이고, 그 예매는 내 예매에서 빠지며 좌석은 AVAILABLE이다(Issue #104).
//   모의 환불이 한 번만 불렸는지는 HTTP로 볼 수 없어 백엔드 동시성 테스트(ReservationCancelConcurrencyTest)가 본다.
// - 모든 시나리오에서 5xx·연결 실패는 0건이다.
//
// '동시에'는 http.batch다: 요청마다 연결을 따로 열어 한꺼번에 보낸다(batchPerHost를 요청 수보다 크게 둔다).
// 라운드마다 결과를 판정하고, 라운드의 검사가 모두 맞을 때만 rN_rounds_passed를 1 올린다. 임계값은 '모든 라운드가 통과'(count==라운드 수)다.
// 라운드가 하나도 돌지 않거나(설정 실패) 일부만 돌아도 실패한다.

import { check } from 'k6';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

import {
  availableSeatIds, body, cancelRequest, code, getHold, holdRequest, idempotencyKey, listPerformances, myReservations, paymentRequest,
  performanceDetail, release, sendBatch, seatsById, signUpAll, signupRequest, tally,
} from './lib/api.js';

const R1_USERS = 20; // 한 좌석을 함께 노리는 사용자 수
const R1_SINGLE_ROUNDS = 10; // 한 좌석 라운드
const R1_BUNDLE_ROUNDS = 5; // 같은 두 좌석을 반대 순서로 담은 묶음 라운드
const R1_ROUNDS = R1_SINGLE_ROUNDS + R1_BUNDLE_ROUNDS;
const R5_ROUNDS = 5;
const R5_REQUESTS = 10; // 한 라운드에 같은 키로 보내는 결제 수
const R8_ROUNDS = 3; // 아이디 라운드와 닉네임 라운드를 각각 이만큼
const R8_REQUESTS = 10;
const R9_ROUNDS = 5;
const R9_REQUESTS = 10; // 한 라운드에 같은 예매로 보내는 취소 수
const R9_SEATS = 2; // 라운드마다 예매하는 좌석 수
// R9: 시작 20분 전부터는 취소할 수 없다. 검사 중에 마감이 오지 않게 시작까지 이보다 많이 남은 공연만 고른다.
const R9_MIN_LEAD_MS = 60 * 60 * 1000;

const r1RoundsPassed = new Counter('r1_rounds_passed');
const r5RoundsPassed = new Counter('r5_rounds_passed');
const r8RoundsPassed = new Counter('r8_rounds_passed');
const r9RoundsPassed = new Counter('r9_rounds_passed');

export const options = {
  scenarios: {
    // 시나리오는 함께 시작한다. 공연·좌석·계정이 서로 겹치지 않아 결과가 섞이지 않고, 서로에게 배경 부하가 된다.
    r1_same_seat: { executor: 'per-vu-iterations', vus: 1, iterations: R1_ROUNDS, exec: 'r1SameSeat', maxDuration: '2m' },
    r5_same_key: { executor: 'per-vu-iterations', vus: 1, iterations: R5_ROUNDS, exec: 'r5SameKey', maxDuration: '2m' },
    r8_same_account: { executor: 'per-vu-iterations', vus: 1, iterations: R8_ROUNDS * 2, exec: 'r8SameAccount', maxDuration: '2m' },
    r9_same_reservation: { executor: 'per-vu-iterations', vus: 1, iterations: R9_ROUNDS, exec: 'r9SameReservation', maxDuration: '2m' },
  },
  // http.batch가 요청 수만큼 연결을 열어 함께 보내게 한다(기본값은 호스트당 6개).
  batch: 50,
  batchPerHost: 50,
  setupTimeout: '2m',
  thresholds: {
    r1_rounds_passed: [`count==${R1_ROUNDS}`],
    r5_rounds_passed: [`count==${R5_ROUNDS}`],
    r8_rounds_passed: [`count==${R8_ROUNDS * 2}`],
    r9_rounds_passed: [`count==${R9_ROUNDS}`],
    server_errors: ['count==0'],
    'checks{rule:R1}': ['rate==1'],
    'checks{rule:R5}': ['rate==1'],
    'checks{rule:R8}': ['rate==1'],
    'checks{rule:R9}': ['rate==1'],
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

/** 빈 좌석이 need석 이상인 공연을 앞에서부터 찾는다. exclude의 공연과 시작까지 minLeadMs 이하로 남은 공연은 건너뛴다. */
function findPerformance(need, exclude, minLeadMs = 0) {
  for (const p of listPerformances()) {
    if (exclude.indexOf(p.id) >= 0) continue;
    if (Date.parse(p.startsAt) - Date.now() <= minLeadMs) continue;
    const seats = availableSeatIds(performanceDetail(p.id));
    if (seats.length >= need) return { id: p.id, seats: seats.slice(0, need) };
  }
  throw new Error(`빈 좌석이 ${need}석 이상인 공연이 없다`);
}

export function setup() {
  const pad = (n) => String(n).padStart(2, '0');
  const r1Tokens = signUpAll(
    Array.from({ length: R1_USERS }, (_, i) => ({ username: `r1u${pad(i)}`, nickname: `R1관객${pad(i)}` })), 10);
  const r5Tokens = signUpAll(
    Array.from({ length: R5_ROUNDS }, (_, i) => ({ username: `r5u${pad(i)}`, nickname: `R5관객${pad(i)}` })), 10);
  const r1Perf = findPerformance(R1_SINGLE_ROUNDS + R1_BUNDLE_ROUNDS * 2, []);
  const r9Tokens = signUpAll(
    Array.from({ length: R9_ROUNDS }, (_, i) => ({ username: `r9u${pad(i)}`, nickname: `R9관객${pad(i)}` })), 10);
  const r5Perf = findPerformance(R5_ROUNDS, [r1Perf.id]);
  const r9Perf = findPerformance(R9_ROUNDS * R9_SEATS, [r1Perf.id, r5Perf.id], R9_MIN_LEAD_MS);
  return { r1Tokens, r5Tokens, r9Tokens, r1Perf, r5Perf, r9Perf };
}

/** R1 한 라운드: 20명이 같은 좌석(또는 같은 두 좌석을 반대 순서로 담은 묶음)을 동시에 선점한다. */
export function r1SameSeat(data) {
  const round = exec.scenario.iterationInTest;
  const perf = data.r1Perf;
  const bundle = round >= R1_SINGLE_ROUNDS;
  let seatIds;
  if (bundle) {
    const k = R1_SINGLE_ROUNDS + (round - R1_SINGLE_ROUNDS) * 2;
    seatIds = [perf.seats[k], perf.seats[k + 1]];
  } else {
    seatIds = [perf.seats[round]];
  }
  const what = bundle ? '같은 두 좌석을 반대 순서로 담은 묶음' : '한 좌석';

  // 묶음 라운드는 절반이 [a, b], 절반이 [b, a]로 담는다. 서버는 요청 순서와 상관없이 id 오름차순으로 잠가야 교착 상태(500)가 나지 않는다(spec 2.4).
  const responses = sendBatch(data.r1Tokens.map((token, i) =>
    holdRequest(token, perf.id, bundle && i % 2 === 1 ? seatIds.slice().reverse() : seatIds)));
  const winners = [];
  responses.forEach((res, i) => {
    if (res.status === 201) winners.push({ token: data.r1Tokens[i], holdId: body(res).id });
  });
  const conflicts = responses.filter((res) => res.status === 409 && code(res) === 'SEAT_ALREADY_HELD').length;
  const serverFailures = responses.filter((res) => res.status === 0 || res.status >= 500).length;

  // 이긴 선점만 좌석을 잡고 있는지 DB의 최종 상태로 본다: 좌석이 모두 HELD이고, 이긴 사용자가 자기 선점을 조회하면 그 좌석들이다.
  const seats = seatsById(performanceDetail(perf.id));
  let finalState = winners.length === 1 && seatIds.every((id) => seats[id] && seats[id].status === 'HELD');
  if (finalState) {
    const hold = getHold(winners[0].token, winners[0].holdId);
    finalState = hold.status === 200 && body(hold).seats.map((s) => s.id).sort().join() === seatIds.slice().sort().join();
  }

  const ok = check(null, {
    [`R1: 서로 다른 사용자 ${R1_USERS}명이 ${what}을 동시에 선점하면 201은 1건이다`]: () => winners.length === 1,
    [`R1: ${what}을 동시에 선점한 나머지 ${R1_USERS - 1}건은 409 SEAT_ALREADY_HELD다`]: () => conflicts === R1_USERS - 1,
    [`R1: ${what}을 동시에 선점해도 5xx·연결 실패는 0건이다`]: () => serverFailures === 0,
    [`R1: ${what}은 이긴 선점 하나만 잡는다(좌석 HELD, 이긴 사용자의 선점 조회에 그 좌석)`]: () => finalState,
  }, { rule: 'R1' });
  if (ok) {
    r1RoundsPassed.add(1);
  } else {
    console.error(`R1 라운드 ${round}(${what}, 좌석 ${seatIds.join(',')}): ${tally(responses)}, 최종 상태 ${finalState ? '맞음' : '틀림'}`);
  }

  // 다음 라운드에서 같은 사용자가 4석 한도(R2)에 걸리지 않게 이긴 선점을 해제한다.
  winners.forEach((w) => release(w.token, w.holdId));
}

/** R5 한 라운드: 한 사용자가 선점 1건을 같은 멱등 키로 동시에 10번 결제한다. */
export function r5SameKey(data) {
  const round = exec.scenario.iterationInTest;
  const token = data.r5Tokens[round];
  const seatId = data.r5Perf.seats[round];

  const hold = sendBatch([holdRequest(token, data.r5Perf.id, [seatId])])[0];
  if (hold.status !== 201) {
    throw new Error(`R5 라운드 ${round}: 결제할 선점을 만들지 못했다: ${hold.status} ${hold.body}`);
  }
  const holdId = body(hold).id;
  const key = idempotencyKey(`r5-${round}`);
  const responses = sendBatch(Array.from({ length: R5_REQUESTS }, () => paymentRequest(token, holdId, key)));

  const first = responses[0];
  const allCreated = responses.every((res) => res.status === 201);
  const sameBody = responses.every((res) => res.body === first.body
    && res.headers['Content-Type'] === first.headers['Content-Type']);
  const reservations = body(myReservations(token)) || [];
  const seat = seatsById(performanceDetail(data.r5Perf.id))[seatId];
  const oneReservation = reservations.length === 1
    && reservations[0].seats.length === 1 && reservations[0].seats[0].id === seatId
    && allCreated && reservations[0].id === body(first).reservation.id
    && seat && seat.status === 'SOLD';

  const ok = check(null, {
    [`R5: 같은 멱등 키로 결제 ${R5_REQUESTS}건이 동시에 오면 모두 201이다`]: () => allCreated,
    [`R5: 같은 멱등 키의 동시 결제 ${R5_REQUESTS}건은 응답(상태·Content-Type·본문)이 모두 같다`]: () => allCreated && sameBody,
    'R5: 같은 멱등 키로 동시에 결제해도 예매는 1건이고 그 좌석은 SOLD다': () => oneReservation,
  }, { rule: 'R5' });
  if (ok) {
    r5RoundsPassed.add(1);
  } else {
    console.error(`R5 라운드 ${round}(선점 ${holdId}): ${tally(responses)}, 본문 ${sameBody ? '같음' : '다름'}, 예매 ${reservations.length}건, 좌석 ${seat ? seat.status : '없음'}`);
  }
}

// '관객'을 첫가끝 자모로 나눈 형태(NFD). 서버는 NFC로 바꿔 같은 닉네임으로 판정해야 한다(R8, 결정 0271).
const GWANGAEK_NFD = '관객';

/** R8 한 라운드: 같은 아이디(앞 라운드) 또는 같은 닉네임(뒤 라운드)으로 가입 10건을 동시에 보낸다. */
export function r8SameAccount() {
  const round = exec.scenario.iterationInTest;
  const byUsername = round < R8_ROUNDS;
  const requests = Array.from({ length: R8_REQUESTS }, (_, i) => {
    if (byUsername) {
      return signupRequest(`r8same${round}`, `R8다른${round}n${i}`);
    }
    // 아이디는 모두 다르고 닉네임은 대소문자와 한글 형태(NFC/NFD)만 다르다: Kim0관객, KIM0관객, kim0관객(NFD) ...
    const latin = ['Kim', 'KIM', 'kim', 'kIM'][i % 4];
    const hangul = i % 3 === 0 ? GWANGAEK_NFD : '관객';
    return signupRequest(`r8nick${round}u${i}`, `${latin}${round}${hangul}`);
  });
  const responses = sendBatch(requests);
  const expectedCode = byUsername ? 'USERNAME_TAKEN' : 'NICKNAME_TAKEN';
  const created = responses.filter((res) => res.status === 201).length;
  const taken = responses.filter((res) => res.status === 409 && code(res) === expectedCode).length;

  const name = byUsername
    ? `R8: 같은 아이디로 가입 ${R8_REQUESTS}건이 동시에 오면 201은 1건, 나머지는 409 USERNAME_TAKEN이다`
    : `R8: 대소문자·NFC/NFD만 다른 같은 닉네임으로 가입 ${R8_REQUESTS}건이 동시에 오면 201은 1건, 나머지는 409 NICKNAME_TAKEN이다`;
  const ok = check(null, { [name]: () => created === 1 && taken === R8_REQUESTS - 1 }, { rule: 'R8' });
  if (ok) {
    r8RoundsPassed.add(1);
  } else {
    console.error(`R8 라운드 ${round}(${byUsername ? '아이디' : '닉네임'}): ${tally(responses)}`);
  }
}

/** R9 한 라운드: 한 사용자가 예매 1건(2석)의 취소를 동시에 10번 보낸다. */
export function r9SameReservation(data) {
  const round = exec.scenario.iterationInTest;
  const token = data.r9Tokens[round];
  const perf = data.r9Perf;
  const seatIds = perf.seats.slice(round * R9_SEATS, (round + 1) * R9_SEATS);

  const hold = sendBatch([holdRequest(token, perf.id, seatIds)])[0];
  if (hold.status !== 201) {
    throw new Error(`R9 라운드 ${round}: 예매할 선점을 만들지 못했다: ${hold.status} ${hold.body}`);
  }
  const paid = sendBatch([paymentRequest(token, body(hold).id, idempotencyKey(`r9-${round}`))])[0];
  if (paid.status !== 201) {
    throw new Error(`R9 라운드 ${round}: 취소할 예매를 만들지 못했다: ${paid.status} ${paid.body}`);
  }
  const reservationId = body(paid).reservation.id;

  const responses = sendBatch(Array.from({ length: R9_REQUESTS }, () => cancelRequest(token, reservationId)));
  const allNoContent = responses.every((res) => res.status === 204);
  const serverFailures = responses.filter((res) => res.status === 0 || res.status >= 500).length;
  const reservations = body(myReservations(token));
  const removed = Array.isArray(reservations) && reservations.every((r) => r.id !== reservationId);
  const seats = seatsById(performanceDetail(perf.id));
  const released = seatIds.every((id) => seats[id] && seats[id].status === 'AVAILABLE');

  const ok = check(null, {
    [`R9: 같은 예매에 취소 ${R9_REQUESTS}건이 동시에 오면 모두 204다`]: () => allNoContent,
    'R9: 같은 예매에 취소가 동시에 와도 5xx·연결 실패는 0건이다': () => serverFailures === 0,
    'R9: 같은 예매를 동시에 취소한 뒤 그 예매는 내 예매에서 빠지고 좌석은 AVAILABLE이다': () => removed && released,
  }, { rule: 'R9' });
  if (ok) {
    r9RoundsPassed.add(1);
  } else {
    console.error(`R9 라운드 ${round}(예매 ${reservationId}, 좌석 ${seatIds.join(',')}): ${tally(responses)}, `
      + `내 예매에서 ${removed ? '빠짐' : '남음'}, 좌석 ${released ? 'AVAILABLE' : seatIds.map((id) => (seats[id] ? seats[id].status : '없음')).join(',')}`);
  }
}
