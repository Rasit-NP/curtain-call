// 동시성 정확성 검사(PR마다, ./scripts/verify.sh load → load/run.sh check). Issue #91, 결정 0310·0311.
//
// 실제 HTTP 서버(톰캣 스레드, DB 연결 풀)에 같은 자원을 노리는 요청을 동시에 보내 규칙이 지켜지는지 본다.
// 판정은 정확성만 한다. 지연 시간은 끝의 요약에 기록만 하고 통과 기준으로 쓰지 않는다(공용 러너의 지연 시간은 흔들린다).
//
// - R1: 서로 다른 사용자 20명이 한 좌석을 동시에 선점하면 201은 1건, 나머지는 409 SEAT_ALREADY_HELD. 같은 두 좌석을 반대 순서로 담은 묶음도 본다.
// - R5: 같은 사용자가 결제 준비한 주문 하나의 승인 10건을 같은 주문 번호로 동시에 보내면 모두 같은 201이고 예매는 1건(가짜 토스, Issue #147, 결정 0573의 4번).
// - R8: 같은 아이디, 또는 대소문자·NFC/NFD만 다른 같은 닉네임으로 가입 10건이 동시에 오면 201은 1건, 나머지는 409 USERNAME_TAKEN·NICKNAME_TAKEN.
// - R9: 같은 사용자가 예매 1건의 취소 10건을 동시에 보내면 모두 204이고, 그 예매는 내 예매에서 빠지며 좌석은 AVAILABLE이다(Issue #104).
//   토스 결제 취소(가짜 토스)가 한 번만 불렸는지는 HTTP로 볼 수 없어 백엔드 동시성 테스트(ReservationCancelConcurrencyTest)가 본다.
//   한 결제를 나눠 선물해 생긴 두 예매(보낸 사람의 남은 예매, 받은 사람의 예매)의 취소를 각각 5건씩 동시에 보내면 모두 204이고, 두 예매 모두 내 예매에서 빠지며
//   네 좌석이 AVAILABLE이다(Issue #166). 토스 일부 취소의 금액·횟수와 결제 상태는 백엔드 동시성 테스트(ReservationSplitGiftConcurrencyTest)가 본다.
// - R10: 같은 예매에 선물 5건(받는 사람이 모두 다르다)과 보낸 사람의 취소 5건이 동시에 오면 선물 하나만 204(나머지는 모두 404)이거나 취소가 모두 204(선물은 모두 404)이고,
//   끝난 뒤 그 예매는 이긴 받는 사람의 내 예매에만 있거나 아무에게도 없다. 서로 다른 5명이 한 사람에게 2석 예매를 동시에 선물하면 204는 2건, 나머지는
//   409 HOLD_LIMIT_EXCEEDED이고, 받는 사람의 내 예매는 그 2건(4석)이다(Issue #112). 받는 사람의 결제와 겹치는 경우는 백엔드 동시성 테스트(ReservationGiftConcurrencyTest)가 본다.
//   4석 예매에서 같은 두 좌석을 서로 다른 받는 사람 5명에게 동시에 나눠 선물하면 204는 1건이고 나머지는 409 RESERVATION_CHANGED이며, 그 두 좌석은 이긴 받는 사람의
//   내 예매에만 있고 보낸 사람의 예매는 남은 두 좌석뿐이다(Issue #166).
// - R12: 입장 인원이 작은 공연(줄을 세워 보아 줄이 생기는 공연)에 사용자 10명이 동시에 줄 서면 입장은 입장 인원만큼이고, 기다리는 사람의 순번(ahead)이
//   겹치지 않는다. 10명이 저마다 다른 좌석을 동시에 선점하면 입장한 사람만 201이다. 입장한 사람이 하나씩 나갈 때마다(기다리는 사람들의 순서 확인과 함께)
//   먼저 줄 선 사람부터 입장하고, 입장 수는 입장 인원을 넘지 않는다(Issue #155).
// - R13: 줄을 서지 않은 사용자 20명의 선점(같은 좌석과 다른 좌석)이 동시에 와도 모두 409 ADMISSION_REQUIRED이고 좌석은 AVAILABLE이다(Issue #155).
// - R15: 관객 한 명의 예매 하나에 직원의 입장 처리 10건이 동시에 오면 200은 1건(그 예매번호와 좌석)이고 나머지는 모두 409 ALREADY_CHECKED_IN(덧붙임 checkedInAt이 그 200의 시각)이며,
//   따로 읽은 예매 상세의 checkedInAt도 그 시각이다(Issue #175, 결정 0711). 회차는 e2e 프로필의 입장 처리 시험 회차(오늘 23:59)이고 setup 맨 앞에서 얻는다
//   (시작까지 10분보다 짧게 남았으면 그 날이 끝날 때까지 가장 오래 10분 남짓 기다린다). 다른 라운드는 이 회차를 쓰지 않는다. 직원은 시드 계정 staff.demo다.
// - 선점하는 라운드(R1·R5·R9·R10·R15)의 사용자는 먼저 줄을 서 입장한다(R13). 입장 인원은 API에 나오지 않으므로, 쓸 공연을 고를 때 그 사용자들을 줄 세워 보아
//   모두 바로 입장하는 공연만 쓴다(결정 0622). R1은 라운드마다 다시 줄을 서 입장해 있는지 본다.
// - 모든 시나리오에서 5xx·연결 실패는 0건이다.
//
// '동시에'는 http.batch다: 요청마다 연결을 따로 열어 한꺼번에 보낸다(batchPerHost를 요청 수보다 크게 둔다).
// 라운드마다 결과를 판정하고, 라운드의 검사가 모두 맞을 때만 rN_rounds_passed를 1 올린다. 임계값은 '모든 라운드가 통과'(count==라운드 수)다.
// 라운드가 하나도 돌지 않거나(설정 실패) 일부만 돌아도 실패한다.

import { check } from 'k6';
import exec from 'k6/execution';
import { Counter } from 'k6/metrics';

import {
  admitAll, availableSeatIds, body, cancelRequest, checkInPerformance, checkInRequest, checkQueueRequest, code, confirmRequest, enterQueueRequest, expecting,
  fakePaymentKey, getHold, giftRequest, giftSeatsRequest, holdRequest, leaveQueueRequest, listPerformances, login, myReservations, performanceDetail, prepareRequest,
  queueStatus, release, reservationDetail, sendBatch, seatsById, signUpAll, signupRequest, tally,
} from './lib/api.js';

const R1_USERS = 20; // 한 좌석을 함께 노리는 사용자 수
const R1_SINGLE_ROUNDS = 10; // 한 좌석 라운드
const R1_BUNDLE_ROUNDS = 5; // 같은 두 좌석을 반대 순서로 담은 묶음 라운드
const R1_ROUNDS = R1_SINGLE_ROUNDS + R1_BUNDLE_ROUNDS;
const R5_ROUNDS = 5;
const R5_REQUESTS = 10; // 한 라운드에 같은 주문 번호로 보내는 결제 승인 수
const R8_ROUNDS = 3; // 아이디 라운드와 닉네임 라운드를 각각 이만큼
const R8_REQUESTS = 10;
const R9_ROUNDS = 5;
const R9_REQUESTS = 10; // 한 라운드에 같은 예매로 보내는 취소 수
const R9_SEATS = 2; // 라운드마다 예매하는 좌석 수
const R9_SPLIT_ROUNDS = 3; // 한 결제에서 나뉜 두 예매의 동시 취소 라운드(Issue #166)
const R9_SPLIT_REQUESTS = 5; // 한 라운드에 예매마다 보내는 취소 수
const SPLIT_SEATS = 4; // 나눠 선물하는 예매의 좌석 수(앞 두 좌석은 남고 뒤 두 좌석을 선물한다)
// R9: 시작 20분 전부터는 취소할 수 없다. 검사 중에 마감이 오지 않게 시작까지 이보다 많이 남은 공연만 고른다.
const R9_MIN_LEAD_MS = 60 * 60 * 1000;
const R10_GIFT_CANCEL_ROUNDS = 5; // 같은 예매의 선물·취소 라운드
const R10_GIFTS = 5; // 한 라운드에 같은 예매로 보내는 선물 수(받는 사람이 모두 다르다)
const R10_CANCELS = 5; // 한 라운드에 같은 예매로 보내는 취소 수(보낸 사람)
const R10_FAN_IN_ROUNDS = 3; // 한 사람에게 동시에 선물하는 라운드
const R10_SENDERS = 5; // 한 라운드에 한 사람에게 선물하는 사람 수
const R10_SEATS = 2; // 선물하는 예매의 좌석 수
const R10_SPLIT_ROUNDS = 3; // 같은 좌석을 여럿에게 동시에 나눠 선물하는 라운드(Issue #166)
const R10_SPLIT_GIFTS = 5; // 한 라운드에 같은 좌석으로 보내는 나눠 선물 수(받는 사람이 모두 다르다)
const R10_ROUNDS = R10_GIFT_CANCEL_ROUNDS + R10_FAN_IN_ROUNDS + R10_SPLIT_ROUNDS;
// R10: 받는 사람은 4석까지 가진다(R2). 2석 예매 다섯 건이 한 사람에게 오면 두 건만 받는다.
const R10_ACCEPTED_GIFTS = 4 / R10_SEATS;
const R12_ROUNDS = 3;
const R12_USERS = 10; // 입장 인원이 작은 공연에 함께 줄 서는 사용자 수
const R12_ORDER_STEPS = 3; // 라운드마다 입장한 사람이 하나씩 나가며 순서를 보는 횟수
const R13_ROUNDS = 3;
const R13_USERS = 20; // 줄을 서지 않고 선점하는 사용자 수
const R15_ROUNDS = 3;
const R15_REQUESTS = 10; // 한 라운드에 같은 입장 코드로 보내는 입장 처리 수
// 시드의 직원 계정(spec 2.5). 실행마다 새로 만드는 임시 DB에만 쓴다.
const STAFF_USERNAME = 'staff.demo';
const STAFF_PASSWORD = 'staff1234';

const r1RoundsPassed = new Counter('r1_rounds_passed');
const r5RoundsPassed = new Counter('r5_rounds_passed');
const r8RoundsPassed = new Counter('r8_rounds_passed');
const r9RoundsPassed = new Counter('r9_rounds_passed');
const r10RoundsPassed = new Counter('r10_rounds_passed');
const r12RoundsPassed = new Counter('r12_rounds_passed');
const r13RoundsPassed = new Counter('r13_rounds_passed');
const r15RoundsPassed = new Counter('r15_rounds_passed');

export const options = {
  scenarios: {
    // 시나리오는 함께 시작한다. 공연·좌석·계정이 서로 겹치지 않아 결과가 섞이지 않고, 서로에게 배경 부하가 된다.
    r1_same_seat: { executor: 'per-vu-iterations', vus: 1, iterations: R1_ROUNDS, exec: 'r1SameSeat', maxDuration: '2m' },
    r5_same_order: { executor: 'per-vu-iterations', vus: 1, iterations: R5_ROUNDS, exec: 'r5SameOrder', maxDuration: '2m' },
    r8_same_account: { executor: 'per-vu-iterations', vus: 1, iterations: R8_ROUNDS * 2, exec: 'r8SameAccount', maxDuration: '2m' },
    r9_same_reservation: { executor: 'per-vu-iterations', vus: 1, iterations: R9_ROUNDS, exec: 'r9SameReservation', maxDuration: '2m' },
    r10_gift_or_cancel: {
      executor: 'per-vu-iterations', vus: 1, iterations: R10_GIFT_CANCEL_ROUNDS, exec: 'r10GiftOrCancel', maxDuration: '2m',
    },
    r10_gifts_to_one: { executor: 'per-vu-iterations', vus: 1, iterations: R10_FAN_IN_ROUNDS, exec: 'r10GiftsToOne', maxDuration: '2m' },
    r9_split_cancels: { executor: 'per-vu-iterations', vus: 1, iterations: R9_SPLIT_ROUNDS, exec: 'r9SplitCancels', maxDuration: '2m' },
    r10_same_split_seats: { executor: 'per-vu-iterations', vus: 1, iterations: R10_SPLIT_ROUNDS, exec: 'r10SameSplitSeats', maxDuration: '2m' },
    r12_queue_order: { executor: 'per-vu-iterations', vus: 1, iterations: R12_ROUNDS, exec: 'r12QueueOrder', maxDuration: '2m' },
    r13_without_admission: { executor: 'per-vu-iterations', vus: 1, iterations: R13_ROUNDS, exec: 'r13WithoutAdmission', maxDuration: '2m' },
    r15_same_ticket: { executor: 'per-vu-iterations', vus: 1, iterations: R15_ROUNDS, exec: 'r15SameTicket', maxDuration: '2m' },
  },
  // http.batch가 요청 수만큼 연결을 열어 함께 보내게 한다(기본값은 호스트당 6개).
  batch: 50,
  batchPerHost: 50,
  // 입장 처리 시험 회차를 기다리면(자정 근처, 가장 오래 10분 5초) setup이 그만큼 길어진다(결정 0711의 4번).
  setupTimeout: '15m',
  thresholds: {
    r1_rounds_passed: [`count==${R1_ROUNDS}`],
    r5_rounds_passed: [`count==${R5_ROUNDS}`],
    r8_rounds_passed: [`count==${R8_ROUNDS * 2}`],
    r9_rounds_passed: [`count==${R9_ROUNDS + R9_SPLIT_ROUNDS}`],
    r10_rounds_passed: [`count==${R10_ROUNDS}`],
    r12_rounds_passed: [`count==${R12_ROUNDS}`],
    r13_rounds_passed: [`count==${R13_ROUNDS}`],
    r15_rounds_passed: [`count==${R15_ROUNDS}`],
    server_errors: ['count==0'],
    'checks{rule:R1}': ['rate==1'],
    'checks{rule:R5}': ['rate==1'],
    'checks{rule:R8}': ['rate==1'],
    'checks{rule:R9}': ['rate==1'],
    'checks{rule:R10}': ['rate==1'],
    'checks{rule:R12}': ['rate==1'],
    'checks{rule:R13}': ['rate==1'],
    'checks{rule:R15}': ['rate==1'],
  },
  summaryTrendStats: ['avg', 'med', 'p(95)', 'p(99)', 'max'],
};

/**
 * 빈 좌석이 need석 이상인 공연을 앞에서부터 찾는다. exclude의 공연과 시작까지 minLeadMs 이하로 남은 공연은 건너뛴다.
 * admitTokens가 있으면 그 사용자들을 줄 세워 모두 바로 입장하는 공연만 고른다(R13. 입장 인원이 작은 공연은 건너뛴다).
 */
function findPerformance(need, exclude, minLeadMs = 0, admitTokens = []) {
  for (const p of listPerformances()) {
    if (exclude.indexOf(p.id) >= 0) continue;
    if (Date.parse(p.startsAt) - Date.now() <= minLeadMs) continue;
    const seats = availableSeatIds(performanceDetail(p.id));
    if (seats.length < need) continue;
    if (admitTokens.length > 0 && !admitAll(admitTokens, p.id)) continue;
    return { id: p.id, seats: seats.slice(0, need) };
  }
  throw new Error(`빈 좌석이 ${need}석 이상이고 사용자 ${admitTokens.length}명이 모두 입장하는 공연이 없다`);
}

/**
 * R12: 사용자들을 함께 줄 세웠을 때 줄이 생기는(입장 인원 < 사용자 수) 공연을 찾는다. 입장 인원은 API에 나오지 않으므로 그때 입장한 수로 안다.
 * 찾으면 모두 줄에서 빼고 { id, capacity, seats }를 돌려준다.
 */
function findQueuedPerformance(tokens, exclude) {
  for (const p of listPerformances()) {
    if (exclude.indexOf(p.id) >= 0) continue;
    const seats = availableSeatIds(performanceDetail(p.id));
    if (seats.length < tokens.length) continue;
    const statuses = sendBatch(tokens.map((t) => enterQueueRequest(t, p.id))).map(queueStatus);
    sendBatch(tokens.map((t) => leaveQueueRequest(t, p.id)));
    const admitted = statuses.filter((st) => st === 'ADMITTED 0').length;
    if (admitted >= 1 && admitted < tokens.length) return { id: p.id, capacity: admitted, seats: seats.slice(0, tokens.length) };
  }
  throw new Error(`사용자 ${tokens.length}명이 줄을 서면 줄이 생기는(입장 인원이 작은) 공연이 없다`);
}

export function setup() {
  const pad = (n) => String(n).padStart(2, '0');
  // R15: 입장 처리 시험 회차를 맨 앞에서 얻는다. 자정 근처면 여기서 기다리므로, 다른 라운드 사용자를 입장시키기(입장 5분) 전에 끝낸다(결정 0711의 4번).
  // 다른 라운드는 이 회차를 고르지 않는다.
  const r15Perf = checkInPerformance();
  const r15Seats = availableSeatIds(performanceDetail(r15Perf.id)).slice(0, R15_ROUNDS);
  if (r15Seats.length < R15_ROUNDS) {
    throw new Error(`입장 처리 시험 회차 ${r15Perf.id}에 빈 좌석이 ${R15_ROUNDS}석보다 적다`);
  }
  const r15Audience = signUpAll(
    Array.from({ length: R15_ROUNDS }, (_, i) => ({ username: `r15u${pad(i)}`, nickname: `R15관객${pad(i)}` })), 10);
  const r15Staff = login(STAFF_USERNAME, STAFF_PASSWORD);
  const trial = [r15Perf.id];
  const r1Tokens = signUpAll(
    Array.from({ length: R1_USERS }, (_, i) => ({ username: `r1u${pad(i)}`, nickname: `R1관객${pad(i)}` })), 10);
  const r5Tokens = signUpAll(
    Array.from({ length: R5_ROUNDS }, (_, i) => ({ username: `r5u${pad(i)}`, nickname: `R5관객${pad(i)}` })), 10);
  const r1Perf = findPerformance(R1_SINGLE_ROUNDS + R1_BUNDLE_ROUNDS * 2, trial, 0, r1Tokens);
  const r9Tokens = signUpAll(
    Array.from({ length: R9_ROUNDS }, (_, i) => ({ username: `r9u${pad(i)}`, nickname: `R9관객${pad(i)}` })), 10);
  const r5Perf = findPerformance(R5_ROUNDS, trial.concat([r1Perf.id]), 0, r5Tokens);
  const r9Perf = findPerformance(R9_ROUNDS * R9_SEATS, trial.concat([r1Perf.id, r5Perf.id]), R9_MIN_LEAD_MS, r9Tokens);

  // R10: 계정은 라운드마다 따로 둔다(받는 사람이 앞 라운드에서 받은 좌석이 4석 한도에 섞이지 않게).
  const r10Senders = withTokens(Array.from({ length: R10_GIFT_CANCEL_ROUNDS }, (_, i) => ({ username: `r10s${pad(i)}`, nickname: `R10보냄${pad(i)}` })));
  const r10Recipients = withTokens(Array.from({ length: R10_GIFT_CANCEL_ROUNDS * R10_GIFTS },
    (_, i) => ({ username: `r10r${pad(i)}`, nickname: `R10받음${pad(i)}` })));
  const r10FanSenders = withTokens(Array.from({ length: R10_FAN_IN_ROUNDS * R10_SENDERS },
    (_, i) => ({ username: `r10fs${pad(i)}`, nickname: `R10줌${pad(i)}` })));
  const r10FanRecipients = withTokens(Array.from({ length: R10_FAN_IN_ROUNDS }, (_, i) => ({ username: `r10fr${pad(i)}`, nickname: `R10모음${pad(i)}` })));
  const r10Perf = findPerformance(R10_GIFT_CANCEL_ROUNDS * R10_SEATS, trial.concat([r1Perf.id, r5Perf.id, r9Perf.id]), R9_MIN_LEAD_MS,
    r10Senders.map((u) => u.token));
  const r10FanPerf = findPerformance(R10_FAN_IN_ROUNDS * R10_SENDERS * R10_SEATS, trial.concat([r1Perf.id, r5Perf.id, r9Perf.id, r10Perf.id]), R9_MIN_LEAD_MS,
    r10FanSenders.map((u) => u.token));

  // 나눠 선물(Issue #166): 라운드마다 보낸 사람 하나와 받는 사람(R9는 하나, R10은 다섯)을 따로 둔다.
  const r9SplitSenders = withTokens(Array.from({ length: R9_SPLIT_ROUNDS }, (_, i) => ({ username: `r9ps${pad(i)}`, nickname: `R9나눔${pad(i)}` })));
  const r9SplitRecipients = withTokens(Array.from({ length: R9_SPLIT_ROUNDS }, (_, i) => ({ username: `r9pr${pad(i)}`, nickname: `R9받음${pad(i)}` })));
  const r10SplitSenders = withTokens(Array.from({ length: R10_SPLIT_ROUNDS }, (_, i) => ({ username: `r10ps${pad(i)}`, nickname: `R10나눔${pad(i)}` })));
  const r10SplitRecipients = withTokens(Array.from({ length: R10_SPLIT_ROUNDS * R10_SPLIT_GIFTS },
    (_, i) => ({ username: `r10pr${pad(i)}`, nickname: `R10나눠받음${pad(i)}` })));
  const splitUsed = trial.concat([r1Perf.id, r5Perf.id, r9Perf.id, r10Perf.id, r10FanPerf.id]);
  const r9SplitPerf = findPerformance(R9_SPLIT_ROUNDS * SPLIT_SEATS, splitUsed, R9_MIN_LEAD_MS, r9SplitSenders.map((u) => u.token));
  const r10SplitPerf = findPerformance(R10_SPLIT_ROUNDS * SPLIT_SEATS, splitUsed.concat([r9SplitPerf.id]), R9_MIN_LEAD_MS,
    r10SplitSenders.map((u) => u.token));

  // R12·R13: 줄 서는 사용자와 줄을 서지 않는 사용자. 공연은 위 라운드와 겹치지 않는다.
  const r12Tokens = signUpAll(
    Array.from({ length: R12_USERS }, (_, i) => ({ username: `r12u${pad(i)}`, nickname: `R12관객${pad(i)}` })), 10);
  const r13Tokens = signUpAll(
    Array.from({ length: R13_USERS }, (_, i) => ({ username: `r13u${pad(i)}`, nickname: `R13관객${pad(i)}` })), 10);
  const used = splitUsed.concat([r9SplitPerf.id, r10SplitPerf.id]);
  const r12Perf = findQueuedPerformance(r12Tokens, used);
  const r13Perf = findPerformance(R13_USERS, used.concat([r12Perf.id]));
  return {
    r1Tokens, r5Tokens, r9Tokens, r1Perf, r5Perf, r9Perf, r10Senders, r10Recipients, r10FanSenders, r10FanRecipients, r10Perf, r10FanPerf,
    r9SplitSenders, r9SplitRecipients, r9SplitPerf, r10SplitSenders, r10SplitRecipients, r10SplitPerf,
    r12Tokens, r12Perf, r13Tokens, r13Perf, r15Perf, r15Seats, r15Audience, r15Staff,
  };
}

/** 계정을 만들고 [{username, nickname, token}]으로 돌려준다. */
function withTokens(accounts) {
  const tokens = signUpAll(accounts, 10);
  return accounts.map((a, i) => Object.assign({ token: tokens[i] }, a));
}

/** 결제 준비해 주문(orderId, amount)을 돌려준다. 실패하면 라운드가 전제를 갖추지 못한 것이라 멈춘다. */
function prepare(token, holdId, label) {
  const prepared = sendBatch([prepareRequest(token, holdId)])[0];
  if (prepared.status !== 201) {
    throw new Error(`${label}: 결제를 준비하지 못했다: ${prepared.status} ${prepared.body}`);
  }
  return body(prepared);
}

/** 선점하고 결제 준비 → 승인해 예매를 만들고 예매 id를 돌려준다. 하나라도 실패하면 라운드가 전제를 갖추지 못한 것이라 멈춘다. */
function reserve(token, performanceId, seatIds, label) {
  const hold = sendBatch([holdRequest(token, performanceId, seatIds)])[0];
  if (hold.status !== 201) {
    throw new Error(`${label}: 예매할 선점을 만들지 못했다: ${hold.status} ${hold.body}`);
  }
  const order = prepare(token, body(hold).id, label);
  const paid = sendBatch([confirmRequest(token, order, fakePaymentKey(order))])[0];
  if (paid.status !== 201) {
    throw new Error(`${label}: 예매를 만들지 못했다: ${paid.status} ${paid.body}`);
  }
  return body(paid).reservation.id;
}

/** 사용자의 내 예매 중 예매 id가 reservationId인 것. 없으면 undefined. */
function findMine(token, reservationId) {
  const mine = body(myReservations(token));
  return Array.isArray(mine) ? mine.find((r) => r.id === reservationId) : undefined;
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

  // 라운드마다 먼저 줄을 서 입장해 있는지 본다(R13). setup에서 입장했으므로 줄 서기는 그대로 ADMITTED다.
  const queued = sendBatch(data.r1Tokens.map((token) => enterQueueRequest(token, perf.id))).map(queueStatus);
  const allAdmitted = queued.every((st) => st === 'ADMITTED 0');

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
    [`R1: 입장한 사용자 ${R1_USERS}명이 다시 줄을 서도 모두 입장해 있다`]: () => allAdmitted,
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

/** R5 한 라운드: 한 사용자가 선점 1건을 결제 준비하고, 그 주문의 승인을 같은 주문 번호로 동시에 10번 보낸다. */
export function r5SameOrder(data) {
  const round = exec.scenario.iterationInTest;
  const token = data.r5Tokens[round];
  const seatId = data.r5Perf.seats[round];

  const hold = sendBatch([holdRequest(token, data.r5Perf.id, [seatId])])[0];
  if (hold.status !== 201) {
    throw new Error(`R5 라운드 ${round}: 결제할 선점을 만들지 못했다: ${hold.status} ${hold.body}`);
  }
  const holdId = body(hold).id;
  const order = prepare(token, holdId, `R5 라운드 ${round}`);
  const responses = sendBatch(Array.from({ length: R5_REQUESTS }, () => confirmRequest(token, order, fakePaymentKey(order))));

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
    [`R5: 같은 주문 번호의 결제 승인 ${R5_REQUESTS}건이 동시에 오면 모두 201이다`]: () => allCreated,
    [`R5: 같은 주문 번호의 동시 승인 ${R5_REQUESTS}건은 응답(상태·Content-Type·본문)이 모두 같다`]: () => allCreated && sameBody,
    'R5: 같은 주문 번호로 동시에 승인해도 예매는 1건이고 그 좌석은 SOLD다': () => oneReservation,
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
  const order = prepare(token, body(hold).id, `R9 라운드 ${round}`);
  const paid = sendBatch([confirmRequest(token, order, fakePaymentKey(order))])[0];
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

/** 보낸 사람이 받는 사람에게 앞서 나눠 선물한 예매를 받는 사람의 내 예매에서 찾는다(보낸 사람 닉네임으로). 없으면 undefined. */
function findReceived(recipient, sender) {
  const mine = body(myReservations(recipient.token));
  return Array.isArray(mine) ? mine.find((r) => r.giftedBy === sender.nickname) : undefined;
}

/**
 * R9 한 라운드(Issue #166): 4석 예매의 뒤 두 좌석을 받는 사람에게 나눠 선물한 뒤, 보낸 사람의 남은 예매와 받는 사람의 예매 취소를 각각 5건씩 동시에 보낸다.
 * 같은 결제의 취소는 결제 행에서, 같은 예매의 취소는 예매 행에서 한 줄로 서므로(spec 2.4) 모두 204이고 두 예매 모두 내 예매에서 빠지며 네 좌석이 AVAILABLE이다.
 */
export function r9SplitCancels(data) {
  const round = exec.scenario.iterationInTest;
  const sender = data.r9SplitSenders[round];
  const recipient = data.r9SplitRecipients[round];
  const perf = data.r9SplitPerf;
  const seatIds = perf.seats.slice(round * SPLIT_SEATS, (round + 1) * SPLIT_SEATS);
  const original = reserve(sender.token, perf.id, seatIds, `R9 나눠 선물 라운드 ${round}`);
  const gifted = sendBatch([giftSeatsRequest(sender.token, original, recipient.nickname, seatIds.slice(2))])[0];
  if (gifted.status !== 204) {
    throw new Error(`R9 나눠 선물 라운드 ${round}: 나눠 선물하지 못했다: ${gifted.status} ${gifted.body}`);
  }
  const received = findReceived(recipient, sender);
  if (received === undefined) {
    throw new Error(`R9 나눠 선물 라운드 ${round}: 받는 사람의 내 예매에 나뉜 예매가 없다`);
  }

  // 두 예매의 취소를 번갈아 담아 어느 한쪽이 batch 앞쪽에 몰리지 않게 한다.
  const requests = [];
  for (let i = 0; i < R9_SPLIT_REQUESTS; i += 1) {
    requests.push(cancelRequest(sender.token, original));
    requests.push(cancelRequest(recipient.token, received.id));
  }
  const responses = sendBatch(requests);
  const allNoContent = responses.every((res) => res.status === 204);
  const serverFailures = responses.filter((res) => res.status === 0 || res.status >= 500).length;
  const removed = findMine(sender.token, original) === undefined && findMine(recipient.token, received.id) === undefined;
  const seats = seatsById(performanceDetail(perf.id));
  const released = seatIds.every((id) => seats[id] && seats[id].status === 'AVAILABLE');

  const ok = check(null, {
    [`R9: 한 결제에서 나뉜 두 예매의 취소가 예매마다 ${R9_SPLIT_REQUESTS}건씩 동시에 오면 모두 204다`]: () => allNoContent,
    'R9: 한 결제에서 나뉜 두 예매를 동시에 취소해도 5xx·연결 실패는 0건이다': () => serverFailures === 0,
    'R9: 한 결제에서 나뉜 두 예매를 동시에 취소한 뒤 두 예매 모두 내 예매에서 빠지고 네 좌석은 AVAILABLE이다': () => removed && released,
  }, { rule: 'R9' });
  if (ok) {
    r9RoundsPassed.add(1);
  } else {
    console.error(`R9 나눠 선물 취소 라운드 ${round}(예매 ${original}·${received.id}): ${tally(responses)}, `
      + `내 예매에서 ${removed ? '빠짐' : '남음'}, 좌석 ${seatIds.map((id) => (seats[id] ? seats[id].status : '없음')).join(',')}`);
  }
}

/**
 * R10 한 라운드: 한 사용자가 예매 1건(2석)을 받는 사람 5명에게 선물하는 요청 5건과 그 예매의 취소 5건을 동시에 보낸다.
 * 같은 예매의 선물·취소는 예매 행에서 한 줄로 서므로(spec 2.4) 결과는 둘 중 하나다: 선물이 먼저면 선물 하나만 204이고 나머지 선물(다른 받는 사람)과 취소는 404,
 * 취소가 먼저면 취소는 모두 204(이미 취소함)이고 선물은 모두 404. 진 쪽의 404는 규칙대로의 결과라 http_req_failed에 세지 않는다.
 */
export function r10GiftOrCancel(data) {
  const round = exec.scenario.iterationInTest;
  const sender = data.r10Senders[round];
  const recipients = data.r10Recipients.slice(round * R10_GIFTS, (round + 1) * R10_GIFTS);
  const perf = data.r10Perf;
  const seatIds = perf.seats.slice(round * R10_SEATS, (round + 1) * R10_SEATS);
  const reservationId = reserve(sender.token, perf.id, seatIds, `r10-gift-cancel-${round}`);

  // 선물과 취소를 번갈아 담아 어느 한쪽이 batch 앞쪽에 몰리지 않게 한다.
  const requests = [];
  for (let i = 0; i < Math.max(R10_GIFTS, R10_CANCELS); i += 1) {
    if (i < R10_GIFTS) requests.push({ kind: 'gift', to: recipients[i], req: expecting(giftRequest(sender.token, reservationId, recipients[i].nickname), 204, 404) });
    if (i < R10_CANCELS) requests.push({ kind: 'cancel', req: expecting(cancelRequest(sender.token, reservationId), 204, 404) });
  }
  const responses = sendBatch(requests.map((r) => r.req));
  const gifts = [];
  const cancels = [];
  responses.forEach((res, i) => (requests[i].kind === 'gift' ? gifts : cancels).push({ res, to: requests[i].to }));
  const isNotFound = (res) => res.status === 404 && code(res) === 'NOT_FOUND';
  const giftWinners = gifts.filter((g) => g.res.status === 204);
  const giftsNotFound = gifts.filter((g) => isNotFound(g.res)).length;
  const cancelsDone = cancels.filter((c) => c.res.status === 204).length;
  const cancelsNotFound = cancels.filter((c) => isNotFound(c.res)).length;
  const serverFailures = responses.filter((res) => res.status === 0 || res.status >= 500).length;
  const giftFirst = giftWinners.length === 1 && giftsNotFound === R10_GIFTS - 1 && cancelsNotFound === R10_CANCELS;
  const cancelFirst = giftWinners.length === 0 && giftsNotFound === R10_GIFTS && cancelsDone === R10_CANCELS;

  // 끝난 뒤: 선물이 이겼으면 그 예매는 이긴 받는 사람의 내 예매에만 보낸 사람 닉네임과 함께 있고 좌석은 SOLD, 취소가 이겼으면 아무에게도 없고 좌석은 AVAILABLE이다.
  const winner = giftWinners.length === 1 ? giftWinners[0].to : null;
  const holders = [sender].concat(recipients).filter((u) => findMine(u.token, reservationId) !== undefined);
  const seats = seatsById(performanceDetail(perf.id));
  let finalState = false;
  if (giftFirst) {
    const received = findMine(winner.token, reservationId);
    finalState = holders.length === 1 && holders[0] === winner && received.giftedBy === sender.nickname
      && seatIds.every((id) => seats[id] && seats[id].status === 'SOLD');
  } else if (cancelFirst) {
    finalState = holders.length === 0 && seatIds.every((id) => seats[id] && seats[id].status === 'AVAILABLE');
  }

  const ok = check(null, {
    [`R10: 같은 예매에 선물 ${R10_GIFTS}건과 취소 ${R10_CANCELS}건이 동시에 오면 선물 하나만 204이거나 취소가 모두 204이고 나머지는 404 NOT_FOUND다`]:
      () => giftFirst || cancelFirst,
    'R10: 같은 예매에 선물과 취소가 동시에 와도 5xx·연결 실패는 0건이다': () => serverFailures === 0,
    'R10: 같은 예매의 선물·취소가 끝난 뒤 그 예매는 이긴 받는 사람의 내 예매에만 있거나(좌석 SOLD) 아무에게도 없다(좌석 AVAILABLE)': () => finalState,
  }, { rule: 'R10' });
  if (ok) {
    r10RoundsPassed.add(1);
  } else {
    console.error(`R10 선물·취소 라운드 ${round}(예매 ${reservationId}): 선물 ${tally(gifts.map((g) => g.res))}, 취소 ${tally(cancels.map((c) => c.res))}, `
      + `가진 사람 ${holders.map((u) => u.username).join(',') || '없음'}, 좌석 ${seatIds.map((id) => (seats[id] ? seats[id].status : '없음')).join(',')}`);
  }
}

/**
 * R10 한 라운드: 서로 다른 5명이 저마다 예매 1건(2석)을 한 사람에게 동시에 선물한다. 선물은 받는 사람의 사용자 행에서 한 줄로 서므로(spec 2.4)
 * 받는 사람은 4석까지 받는다: 204는 2건이고 나머지 3건은 409 HOLD_LIMIT_EXCEEDED다.
 */
export function r10GiftsToOne(data) {
  const round = exec.scenario.iterationInTest;
  const senders = data.r10FanSenders.slice(round * R10_SENDERS, (round + 1) * R10_SENDERS);
  const recipient = data.r10FanRecipients[round];
  const perf = data.r10FanPerf;
  const reservationIds = senders.map((s, j) => {
    const k = (round * R10_SENDERS + j) * R10_SEATS;
    return reserve(s.token, perf.id, perf.seats.slice(k, k + R10_SEATS), `r10-fan-in-${round}-${j}`);
  });

  const responses = sendBatch(senders.map((s, j) => expecting(giftRequest(s.token, reservationIds[j], recipient.nickname), 204, 409)));
  const accepted = [];
  responses.forEach((res, j) => {
    if (res.status === 204) accepted.push({ id: reservationIds[j], from: senders[j].nickname });
  });
  const limited = responses.filter((res) => res.status === 409 && code(res) === 'HOLD_LIMIT_EXCEEDED').length;
  const serverFailures = responses.filter((res) => res.status === 0 || res.status >= 500).length;

  // 끝난 뒤: 받는 사람의 내 예매는 받은 예매들뿐이고(보낸 사람 닉네임과 함께) 좌석은 4석이다.
  const mine = body(myReservations(recipient.token)) || [];
  const seatCount = mine.reduce((sum, r) => sum + r.seats.length, 0);
  const finalState = mine.length === accepted.length && seatCount === accepted.length * R10_SEATS
    && accepted.every((a) => mine.some((r) => r.id === a.id && r.giftedBy === a.from));

  const ok = check(null, {
    [`R10: 서로 다른 ${R10_SENDERS}명이 한 사람에게 ${R10_SEATS}석 예매를 동시에 선물하면 204는 ${R10_ACCEPTED_GIFTS}건이고 나머지는 409 HOLD_LIMIT_EXCEEDED다`]:
      () => accepted.length === R10_ACCEPTED_GIFTS && limited === R10_SENDERS - R10_ACCEPTED_GIFTS,
    'R10: 한 사람에게 동시에 선물해도 5xx·연결 실패는 0건이다': () => serverFailures === 0,
    'R10: 한 사람에게 동시에 선물한 뒤 받는 사람의 내 예매는 받은 예매뿐이고 4석을 넘지 않는다': () => finalState && seatCount <= 4,
  }, { rule: 'R10' });
  if (ok) {
    r10RoundsPassed.add(1);
  } else {
    console.error(`R10 한 사람에게 선물 라운드 ${round}(받는 사람 ${recipient.username}): ${tally(responses)}, 내 예매 ${mine.length}건 ${seatCount}석`);
  }
}

/**
 * R10 한 라운드(Issue #166): 4석 예매의 같은 두 좌석(뒤 두 좌석)을 서로 다른 받는 사람 5명에게 동시에 나눠 선물한다. 같은 예매의 선물은 예매 행에서 한 줄로 서므로(spec 2.4)
 * 먼저 처리된 하나만 204이고, 나머지는 그 예매에 고른 좌석이 없어 409 RESERVATION_CHANGED다. 끝난 뒤 두 좌석은 이긴 받는 사람의 내 예매에만 있고(좌석 SOLD),
 * 보낸 사람의 예매는 앞 두 좌석뿐이다.
 */
export function r10SameSplitSeats(data) {
  const round = exec.scenario.iterationInTest;
  const sender = data.r10SplitSenders[round];
  const recipients = data.r10SplitRecipients.slice(round * R10_SPLIT_GIFTS, (round + 1) * R10_SPLIT_GIFTS);
  const perf = data.r10SplitPerf;
  const seatIds = perf.seats.slice(round * SPLIT_SEATS, (round + 1) * SPLIT_SEATS);
  const chosen = seatIds.slice(2);
  const original = reserve(sender.token, perf.id, seatIds, `R10 나눠 선물 라운드 ${round}`);

  const responses = sendBatch(recipients.map((r) => giftSeatsRequest(sender.token, original, r.nickname, chosen)));
  const winners = [];
  responses.forEach((res, i) => {
    if (res.status === 204) winners.push(recipients[i]);
  });
  const changed = responses.filter((res) => res.status === 409 && code(res) === 'RESERVATION_CHANGED').length;
  const serverFailures = responses.filter((res) => res.status === 0 || res.status >= 500).length;

  // 끝난 뒤: 고른 두 좌석은 이긴 받는 사람의 내 예매 하나에만 있고, 보낸 사람의 예매는 앞 두 좌석이며, 네 좌석 모두 SOLD다.
  const sameSet = (a, b) => a.length === b.length && a.every((id) => b.indexOf(id) >= 0);
  const holders = recipients.filter((r) => findReceived(r, sender) !== undefined);
  const left = findMine(sender.token, original);
  const seats = seatsById(performanceDetail(perf.id));
  let finalState = false;
  if (winners.length === 1) {
    const received = findReceived(winners[0], sender);
    finalState = holders.length === 1 && holders[0] === winners[0] && received.id !== original
      && sameSet(received.seats.map((st) => st.id), chosen)
      && left !== undefined && sameSet(left.seats.map((st) => st.id), seatIds.slice(0, 2))
      && seatIds.every((id) => seats[id] && seats[id].status === 'SOLD');
  }

  const ok = check(null, {
    [`R10: 같은 좌석을 서로 다른 ${R10_SPLIT_GIFTS}명에게 동시에 나눠 선물하면 204는 1건이고 나머지는 409 RESERVATION_CHANGED다`]:
      () => winners.length === 1 && changed === R10_SPLIT_GIFTS - 1,
    'R10: 같은 좌석을 동시에 나눠 선물해도 5xx·연결 실패는 0건이다': () => serverFailures === 0,
    'R10: 같은 좌석을 동시에 나눠 선물한 뒤 그 좌석은 한 사람의 내 예매에만 있고 보낸 사람의 예매는 남은 좌석뿐이다': () => finalState,
  }, { rule: 'R10' });
  if (ok) {
    r10RoundsPassed.add(1);
  } else {
    console.error(`R10 같은 좌석 나눠 선물 라운드 ${round}(예매 ${original}): ${tally(responses)}, `
      + `받은 사람 ${holders.map((u) => u.username).join(',') || '없음'}, 남은 좌석 ${left ? left.seats.map((st) => st.id).join(',') : '없음'}, `
      + `좌석 ${seatIds.map((id) => (seats[id] ? seats[id].status : '없음')).join(',')}`);
  }
}

/**
 * R12 한 라운드: 입장 인원이 작은 공연에 사용자 10명이 동시에 줄 서고, 저마다 다른 좌석을 동시에 선점한 뒤, 입장한 사람이 하나씩 나간다.
 * 입장 인원은 setup에서 줄을 세워 본 입장 수다(API에 나오지 않는다). 끝나면 선점을 해제하고 모두 나가 다음 라운드가 같은 조건에서 시작한다.
 */
export function r12QueueOrder(data) {
  const round = exec.scenario.iterationInTest;
  const perf = data.r12Perf;
  const tokens = data.r12Tokens;
  const entered = sendBatch(tokens.map((t) => enterQueueRequest(t, perf.id)));
  const statuses = entered.map(queueStatus);
  const admitted = [];
  const waiting = []; // [사용자 순번, ahead]
  statuses.forEach((st, i) => {
    if (st === 'ADMITTED 0') admitted.push(i);
    else if (st.startsWith('WAITING ')) waiting.push([i, Number(st.split(' ')[1])]);
  });
  waiting.sort((x, y) => x[1] - y[1]);
  const enteredOk = admitted.length === perf.capacity && admitted.length + waiting.length === tokens.length
    && waiting.every((w, j) => w[1] === j);

  // 저마다 다른 좌석을 동시에 선점한다: 입장한 사람만 201, 기다리는 사람은 409 ADMISSION_REQUIRED.
  const holds = sendBatch(tokens.map((t, i) => holdRequest(t, perf.id, [perf.seats[i]])));
  const holdsOk = holds.every((res, i) => (admitted.indexOf(i) >= 0
    ? res.status === 201 : res.status === 409 && code(res) === 'ADMISSION_REQUIRED'));

  // 입장한 사람이 하나씩 나간다. 나가기와 기다리는 사람들의 순서 확인을 함께 보낸 뒤 다시 확인하면, 먼저 줄 선 사람 하나만 새로 입장해 있다.
  let orderOk = true;
  const inside = admitted.slice();
  let line = waiting.map((w) => w[0]);
  const steps = Math.min(R12_ORDER_STEPS, line.length, inside.length);
  for (let step = 0; step < steps; step += 1) {
    const leaver = inside.shift();
    sendBatch([leaveQueueRequest(tokens[leaver], perf.id)].concat(line.map((i) => checkQueueRequest(tokens[i], perf.id))));
    const after = sendBatch(line.map((i) => checkQueueRequest(tokens[i], perf.id))).map(queueStatus);
    const newly = line.filter((_, j) => after[j] === 'ADMITTED 0');
    const rest = line.filter((_, j) => after[j] !== 'ADMITTED 0');
    const restInOrder = rest.every((i) => after[line.indexOf(i)] === `WAITING ${rest.indexOf(i)}`);
    orderOk = orderOk && newly.length === 1 && newly[0] === line[0] && restInOrder;
    inside.push(...newly);
    line = rest;
  }
  const finalStatuses = sendBatch(tokens.map((t) => checkQueueRequest(t, perf.id))).map(queueStatus);
  const admittedAtEnd = finalStatuses.filter((st) => st === 'ADMITTED 0').length;

  const ok = check(null, {
    [`R12: 사용자 ${R12_USERS}명이 동시에 줄 서면 입장은 입장 인원만큼이고 기다리는 사람의 순번(ahead)이 겹치지 않는다`]: () => enteredOk,
    [`R12: 줄 선 ${R12_USERS}명이 다른 좌석을 동시에 선점하면 입장한 사람만 201이고 나머지는 409 ADMISSION_REQUIRED다`]: () => holdsOk,
    'R12: 입장한 사람이 나갈 때마다 먼저 줄 선 사람부터 입장하고 남은 사람의 순번이 하나씩 당겨진다': () => orderOk,
    'R12: 나가기와 순서 확인이 동시에 와도 입장 수는 입장 인원을 넘지 않는다': () => admittedAtEnd === perf.capacity,
  }, { rule: 'R12' });
  if (ok) {
    r12RoundsPassed.add(1);
  } else {
    console.error(`R12 라운드 ${round}(공연 ${perf.id}, 입장 인원 ${perf.capacity}): 줄 서기 ${statuses.join(',')}, 선점 ${tally(holds)}, `
      + `순서 ${orderOk ? '맞음' : '틀림'}, 끝 ${finalStatuses.join(',')}`);
  }

  holds.forEach((res, i) => {
    if (res.status === 201) release(tokens[i], body(res).id);
  });
  sendBatch(tokens.map((t) => leaveQueueRequest(t, perf.id)));
}

/** R13 한 라운드: 줄을 서지 않은 사용자 20명이 동시에 선점한다(절반은 같은 좌석, 절반은 저마다 다른 좌석). 모두 거절되고 좌석은 그대로다. */
export function r13WithoutAdmission(data) {
  const round = exec.scenario.iterationInTest;
  const perf = data.r13Perf;
  const responses = sendBatch(data.r13Tokens.map((t, i) => holdRequest(t, perf.id, [i % 2 === 0 ? perf.seats[0] : perf.seats[i]])));
  const rejected = responses.filter((res) => res.status === 409 && code(res) === 'ADMISSION_REQUIRED').length;
  const seats = seatsById(performanceDetail(perf.id));
  const untouched = perf.seats.every((id) => seats[id] && seats[id].status === 'AVAILABLE');

  const ok = check(null, {
    [`R13: 줄을 서지 않은 사용자 ${R13_USERS}명의 선점이 동시에 와도 모두 409 ADMISSION_REQUIRED다`]: () => rejected === R13_USERS,
    'R13: 줄을 서지 않은 사용자의 동시 선점 뒤에도 좌석은 AVAILABLE이다': () => untouched,
  }, { rule: 'R13' });
  if (ok) {
    r13RoundsPassed.add(1);
  } else {
    console.error(`R13 라운드 ${round}(공연 ${perf.id}): ${tally(responses)}, 좌석 ${untouched ? '그대로' : '바뀜'}`);
  }
}

/**
 * R15 한 라운드: 관객 하나가 시험 회차에 줄을 서 입장하고(R13) 좌석 하나를 예매한 뒤, 직원이 그 입장 코드로 입장 처리 10건을 동시에 보낸다(결정 0711).
 */
export function r15SameTicket(data) {
  const round = exec.scenario.iterationInTest;
  const token = data.r15Audience[round];
  const perf = data.r15Perf;
  const seatId = data.r15Seats[round];
  const label = `R15 라운드 ${round}`;

  if (!admitAll([token], perf.id)) {
    throw new Error(`${label}: 관객이 시험 회차 ${perf.id}에 바로 입장하지 못했다`);
  }
  const hold = sendBatch([holdRequest(token, perf.id, [seatId])])[0];
  if (hold.status !== 201) {
    throw new Error(`${label}: 예매할 선점을 만들지 못했다: ${hold.status} ${hold.body}`);
  }
  const order = prepare(token, body(hold).id, label);
  const paid = sendBatch([confirmRequest(token, order, fakePaymentKey(order))])[0];
  const reservation = body(paid) && body(paid).reservation;
  if (paid.status !== 201 || !reservation) {
    throw new Error(`${label}: 예매를 만들지 못했다: ${paid.status} ${paid.body}`);
  }
  const before = body(reservationDetail(token, reservation.id));
  if (!before || typeof before.entryCode !== 'string' || before.checkedInAt !== null) {
    throw new Error(`${label}: 예매 상세의 입장 코드를 읽지 못했거나 이미 입장했다: ${JSON.stringify(before)}`);
  }

  const responses = sendBatch(Array.from({ length: R15_REQUESTS }, () => checkInRequest(data.r15Staff, perf.id, before.entryCode)));
  const admitted = responses.filter((res) => res.status === 200);
  const admittedBody = admitted.length === 1 ? body(admitted[0]) : null;
  const checkedInAt = admittedBody ? admittedBody.checkedInAt : undefined;
  const rest = responses.filter((res) => res.status !== 200);
  const restAlready = rest.every((res) => res.status === 409 && code(res) === 'ALREADY_CHECKED_IN'
    && typeof checkedInAt === 'string' && body(res).checkedInAt === checkedInAt);
  const after = body(reservationDetail(token, reservation.id));
  const stored = Boolean(after) && typeof checkedInAt === 'string' && after.checkedInAt === checkedInAt;

  const ok = check(null, {
    [`R15: 같은 표에 입장 처리 ${R15_REQUESTS}건이 동시에 오면 200은 정확히 1건이고 그 예매번호와 좌석을 준다`]: () => admittedBody !== null
      && admittedBody.reservationNumber === before.reservationNumber
      && Array.isArray(admittedBody.seats) && admittedBody.seats.length === 1 && admittedBody.seats[0].id === seatId,
    'R15: 같은 표의 동시 입장 처리에서 나머지는 모두 409 ALREADY_CHECKED_IN이고 덧붙임 checkedInAt이 그 200의 시각이다': () => rest.length === R15_REQUESTS - 1 && restAlready,
    'R15: 같은 표를 동시에 입장 처리한 뒤 예매 상세의 checkedInAt이 그 200의 시각이다': () => stored,
  }, { rule: 'R15' });
  if (ok) {
    r15RoundsPassed.add(1);
  } else {
    console.error(`${label}(회차 ${perf.id}, 예매 ${reservation.id}): ${tally(responses)}, 200의 시각 ${checkedInAt}, `
      + `예매 상세의 시각 ${after ? after.checkedInAt : '읽지 못함'}`);
  }
}
