import { randomUUID } from 'node:crypto';
import { expect, type APIRequestContext } from '@playwright/test';
import type { Account, NewAccount } from './accounts';

/**
 * 테스트 준비와 '다른 사용자'의 행동에 쓰는 API 도우미. `request` 픽스처로 부른다.
 * 경로는 `/api`로 시작하는 상대 경로이고, 프론트엔드 개발 서버(baseURL)가 백엔드로 넘긴다(frontend/CLAUDE.md).
 */

/** 공연 상세의 좌석(spec 5 Seat). 좌석 목록은 row, number 오름차순이다. */
export interface Seat {
  id: number;
  row: string;
  number: number;
  status: 'AVAILABLE' | 'HELD' | 'SOLD';
}

/**
 * 테스트가 고른 공연(회차). 화면에서는 공연 목록의 작품 카드(작품 제목) → 작품 화면 날짜 띠의 위치(dateIndex) → 그날 시간 버튼의 위치(timeIndex)로 고른다.
 * 화면은 작품 목록 API가 준 순서대로 작품 카드를, 회차를 한국 날짜로 묶어 날짜 버튼과 시간 버튼을 보여 준다(spec 7.7, 7.11).
 */
export interface ChosenPerformance {
  id: number;
  /** 작품 제목. 공연 목록의 작품 카드 이름이고, 좌석 선택 화면의 공연 제목이다. */
  title: string;
  /** 작품 화면 날짜 띠에서 이 회차 날짜의 위치(0부터) */
  dateIndex: number;
  /** 그날 시간 버튼 중 이 회차의 위치(0부터) */
  timeIndex: number;
  /** 좌석 한 석의 가격(원). 예매 금액은 가격 × 좌석 수다(spec 2.1). */
  price: number;
  /** 빈 좌석(AVAILABLE). 좌석 순서(row, number)다. */
  availableSeats: Seat[];
}

/** E2E 데이터 초기화(spec 6.9). 데이터를 비우고 시드를 다시 넣는다. 모든 테스트가 beforeEach에서 부른다(e2e/CLAUDE.md). */
export async function resetData(request: APIRequestContext): Promise<void> {
  const response = await request.post('/api/test-support/reset');
  expect(response.status(), 'POST /api/test-support/reset').toBe(204);
}

/**
 * 작품 목록·공연 상세 API로 빈 좌석이 minAvailable석 이상인 첫 회차를 찾는다. 화면의 순서(작품, 날짜, 시간)대로 본다.
 * 초기화 뒤의 id나 시드 값(제목, 좌석 수)을 가정하지 않는다(spec 2.5, 6.9).
 */
export async function findPerformance(request: APIRequestContext, minAvailable: number): Promise<ChosenPerformance> {
  const works = await listWorks(request);
  for (const work of works) {
    for (const [dateIndex, day] of performanceDays(work).entries()) {
      for (const [timeIndex, performance] of day.entries()) {
        const detail = await getJson<{ seats: Seat[] }>(request, `/api/performances/${performance.id}`);
        const availableSeats = detail.seats.filter((seat) => seat.status === 'AVAILABLE');
        if (availableSeats.length >= minAvailable) {
          return { id: performance.id, title: work.title, dateIndex, timeIndex, price: performance.price, availableSeats };
        }
      }
    }
  }
  throw new Error(`빈 좌석이 ${minAvailable}석 이상인 공연이 없다(작품 ${works.length}개)`);
}

/**
 * 작품의 회차를 한국 날짜로 묶은 것. 작품 화면의 날짜 띠(날짜마다 하나)와 그날의 시간 버튼 순서와 같다(spec 7.11).
 * 날짜 표기(`11. 30.(월)`)를 E2E가 다시 만들지 않으려고, 날짜는 한국 시간(UTC+9, 일광 절약 시간 없음)의 년월일로만 묶는다(결정 0345).
 */
export function performanceDays(work: ListedWork): ListedWork['performances'][] {
  const days: ListedWork['performances'][] = [];
  let lastKey: string | null = null;
  for (const performance of work.performances) {
    const key = koreaDayKey(performance.startsAt);
    if (key === lastKey) days[days.length - 1].push(performance);
    else days.push([performance]);
    lastKey = key;
  }
  return days;
}

/**
 * 회차 시작 시각의 한국 날짜(`2026-12-02`, UTC+9, 일광 절약 시간 없음). 작품 화면 주소의 날짜(`?date=`)와 같은 모양이다(spec 7.11).
 * 화면에 보이는 날짜 표기(`12. 2.(수)`)는 아니다.
 */
export function koreaDayKey(startsAt: string): string {
  return new Date(Date.parse(startsAt) + 9 * 60 * 60 * 1000).toISOString().slice(0, 10);
}

/** 작품 목록 API의 작품(spec 5 WorkSummary). 회차는 시작하지 않은 것만 시작 시각순이다(R7). */
export interface ListedWork {
  id: number;
  title: string;
  /** 작품 포스터의 같은 출처 경로이거나 null(spec 5) */
  posterUrl: string | null;
  /** 회차(spec 5 WorkPerformance). remainingSeats는 요청 때 서버가 센 남은 좌석 수, totalSeats는 전체 좌석 수다(#126). */
  performances: { id: number; startsAt: string; venue: string; price: number; remainingSeats: number; totalSeats: number }[];
}

/** 작품 목록 API(GET /api/works)의 작품을 API 순서대로 준다. 공연 목록 화면은 이 순서대로 작품 카드를 보여 준다(spec 7.7). */
export async function listWorks(request: APIRequestContext): Promise<ListedWork[]> {
  return getJson<ListedWork[]>(request, '/api/works');
}

/** 공연 목록의 공연과 그 빈 좌석. 공연장마다 좌석 배치가 다르다(spec 2.5). */
export interface ListedPerformance {
  id: number;
  title: string;
  venue: string;
  /** 작품 포스터의 같은 출처 경로이거나 null(spec 5) */
  posterUrl: string | null;
  /** 빈 좌석(AVAILABLE). 좌석 순서(row, number)다. */
  availableSeats: Seat[];
}

/** 공연 목록 API의 모든 공연을 API 순서대로, 상세 API의 빈 좌석과 함께 준다. */
export async function listPerformances(request: APIRequestContext): Promise<ListedPerformance[]> {
  const performances = await getJson<Omit<ListedPerformance, 'availableSeats'>[]>(request, '/api/performances');
  const listed: ListedPerformance[] = [];
  for (const performance of performances) {
    const detail = await getJson<{ seats: Seat[] }>(request, `/api/performances/${performance.id}`);
    listed.push({ ...performance, availableSeats: detail.seats.filter((seat) => seat.status === 'AVAILABLE') });
  }
  return listed;
}

/** 공연 상세 API로 본 그 공연의 빈 좌석(AVAILABLE). 좌석 순서(row, number)다. */
export async function availableSeatsOf(request: APIRequestContext, performanceId: number): Promise<Seat[]> {
  const detail = await getJson<{ seats: Seat[] }>(request, `/api/performances/${performanceId}`);
  return detail.seats.filter((seat) => seat.status === 'AVAILABLE');
}

/** 공연 상세 API로 본 좌석 하나의 상태 */
export async function seatStatus(request: APIRequestContext, performanceId: number, seatId: number): Promise<Seat['status']> {
  const detail = await getJson<{ seats: Seat[] }>(request, `/api/performances/${performanceId}`);
  const seat = detail.seats.find((candidate) => candidate.id === seatId);
  if (seat === undefined) {
    throw new Error(`공연 ${performanceId}에 좌석 ${seatId}가 없다`);
  }
  return seat.status;
}

/**
 * account로 좌석 묶음을 선점하고(spec 6.4) 선점 id를 준다. 201이어야 한다.
 * 다른 사용자의 행동을 브라우저를 더 띄우지 않고 만든다(e2e/CLAUDE.md).
 */
export async function holdSeats(
  request: APIRequestContext,
  account: Account,
  performanceId: number,
  seatIds: number[],
): Promise<number> {
  const token = await logIn(request, account);
  return hold(request, account, token, performanceId, seatIds);
}

/**
 * account의 선점을 해제한다(spec 6.6). 204여야 한다. 다른 사용자가 잡은 좌석을 다시 풀어 주는 행동을 브라우저 없이 만든다(e2e/CLAUDE.md).
 */
export async function releaseHold(request: APIRequestContext, account: Account, holdId: number): Promise<void> {
  const token = await logIn(request, account);
  const response = await request.delete(`/api/holds/${holdId}`, { headers: { Authorization: `Bearer ${token}` } });
  expect(response.status(), `${account.username}의 DELETE /api/holds/${holdId}`).toBe(204);
}

/**
 * account로 좌석 묶음을 선점하고 결제 준비 → 승인해(spec 6.4, 6.7) 예매 id를 준다. 화면으로 예매하는 것이 시나리오가 아닌 테스트의 준비에 쓴다
 * (예: 360px 검사에서 공연장마다 예매 상세를 열 예매).
 */
export async function reserveSeats(
  request: APIRequestContext,
  account: Account,
  performanceId: number,
  seatIds: number[],
): Promise<number> {
  const token = await logIn(request, account);
  const holdId = await hold(request, account, token, performanceId, seatIds);
  const headers = { Authorization: `Bearer ${token}` };
  // 결제 준비 → 결제 승인(spec 6.7). E2E의 백엔드는 가짜 토스라 결제 키를 검사하지 않으므로 결제창을 거치지 않고 아무 키로 승인한다(spec 6.7.2).
  const prepared = await request.post('/api/payments', { headers, data: { holdId } });
  expect(prepared.status(), `${account.username}의 결제 준비 POST /api/payments`).toBe(201);
  const { orderId, amount } = (await prepared.json()) as { orderId: string; amount: number };
  const confirmed = await request.post('/api/payments/confirm', {
    headers,
    data: { orderId, paymentKey: `fake_${randomUUID()}`, amount },
  });
  expect(confirmed.status(), `${account.username}의 결제 승인 POST /api/payments/confirm`).toBe(201);
  const body = (await confirmed.json()) as { reservation: { id: number } };
  return body.reservation.id;
}

/** 내 예매 상세(spec 5 ReservationDetail) 중 테스트가 보는 항목 */
export interface ReservationDetail {
  id: number;
  reservationNumber: string;
  performance: { id: number; title: string; venue: string; startsAt: string; price: number };
  /** 예매한 좌석. 좌석 순서(row, number)다. */
  seats: { id: number; row: string; number: number }[];
  amount: number;
  cancellation: 'AVAILABLE' | 'ON_SITE' | 'CLOSED';
  /** 그 공연의 모든 좌석 위치(상태 없음) */
  seatMap: { id: number; row: string; number: number; gridRow: number; gridColumn: number }[];
  /** 선물받은 예매면 보낸 사람(결제한 사람)의 닉네임, 아니면 null(R10) */
  giftedBy: string | null;
  /** 이 예매의 결제가 나눠 선물할 수 있는 결제면 true(spec 5, R10) */
  splittable: boolean;
  /** 입장 QR 코드에 담는 입장 코드(R14). 나누거나 통째로 선물하면 바뀐다. */
  entryCode: string;
  /** 입장 처리한 시각이거나 null(R15) */
  checkedInAt: string | null;
}

/** account의 예매 상세 API(spec 6.14). 화면이 보여 준 예매번호·금액·배치도를 실제 서버의 값과 맞춰 볼 때 쓴다. */
export async function getReservationDetail(
  request: APIRequestContext,
  account: Account,
  reservationId: number,
): Promise<ReservationDetail> {
  const token = await logIn(request, account);
  return getJson<ReservationDetail>(request, `/api/reservations/${reservationId}`, token);
}

/**
 * account가 예매의 좌석(seatIds)을 받는 사람에게 선물한다(spec 6.15). 204여야 한다. 좌석이 예매의 일부면 나눠 선물이다(R10).
 * 화면으로 선물하는 것이 시나리오가 아닌 테스트의 준비에 쓴다(예: 시나리오 16의 예전 QR 코드).
 */
export async function giftSeats(
  request: APIRequestContext,
  account: Account,
  reservationId: number,
  recipientNickname: string,
  seatIds: number[],
): Promise<void> {
  const token = await logIn(request, account);
  const response = await request.post(`/api/reservations/${reservationId}/gift`, {
    headers: { Authorization: `Bearer ${token}` },
    data: { recipientNickname, seatIds },
  });
  expect(response.status(), `${account.username}의 POST /api/reservations/${reservationId}/gift`).toBe(204);
}

/** account가 예매를 취소한다(spec 6.13). 204여야 한다. 화면으로 취소하는 것이 시나리오가 아닌 테스트의 준비에 쓴다. */
export async function cancelReservation(request: APIRequestContext, account: Account, reservationId: number): Promise<void> {
  const token = await logIn(request, account);
  const response = await request.post(`/api/reservations/${reservationId}/cancel`, { headers: { Authorization: `Bearer ${token}` } });
  expect(response.status(), `${account.username}의 POST /api/reservations/${reservationId}/cancel`).toBe(204);
}

/**
 * 작품 목록 API에서 회차 performanceId를 찾아 화면에서 고를 위치(작품 제목, 날짜 위치, 시간 위치)와 빈 좌석을 준다.
 * 시험 회차(spec 6.9)처럼 id를 아는 회차를 화면으로 고를 때 쓴다(`choosePerformance`).
 */
export async function locatePerformance(request: APIRequestContext, performanceId: number): Promise<ChosenPerformance> {
  const works = await listWorks(request);
  for (const work of works) {
    for (const [dateIndex, day] of performanceDays(work).entries()) {
      const timeIndex = day.findIndex((performance) => performance.id === performanceId);
      if (timeIndex === -1) continue;
      const availableSeats = await availableSeatsOf(request, performanceId);
      return { id: performanceId, title: work.title, dateIndex, timeIndex, price: day[timeIndex].price, availableSeats };
    }
  }
  throw new Error(`작품 목록 API에 회차 ${performanceId}가 없다(작품 ${works.length}개)`);
}

/** 내 예매 목록(spec 6.8 MyReservation) 중 테스트가 보는 항목 */
export interface MyReservation {
  id: number;
  /** 예매한 좌석. 좌석 순서(row, number)다. */
  seats: { id: number; row: string; number: number }[];
  /** 이 예매의 금액(좌석 수 × 1석 가격, spec 2.2) */
  amount: number;
  /** 선물받은 예매면 보낸 사람(결제한 사람)의 닉네임, 아니면 null(R10) */
  giftedBy: string | null;
}

/** account의 내 예매 API(spec 6.8). 나눠 선물로 생긴 예매(새 예매 id)를 실제 서버에서 찾을 때 쓴다. 예매번호는 이 목록에 없어 예매 상세(getReservationDetail)로 본다. */
export async function listMyReservations(request: APIRequestContext, account: Account): Promise<MyReservation[]> {
  const token = await logIn(request, account);
  return getJson<MyReservation[]>(request, '/api/reservations', token);
}

/**
 * 선점하려면 그 공연에 입장해 있어야 한다(R13). 같은 토큰으로 줄을 서서(spec 6.17) 바로 입장(ADMITTED)했는지 본다.
 * 이미 입장해 있으면 그대로 ADMITTED다. 입장 인원이 작은 회차(인기 공연)는 바로 입장하지 못할 수 있어, 그런 회차는 findCrowdedPerformance로 따로 찾는다.
 */
async function admit(request: APIRequestContext, account: Account, token: string, performanceId: number): Promise<void> {
  expect(await join(request, account, token, performanceId), `${account.username}의 줄 서기 결과(바로 입장해야 한다)`).toEqual({
    status: 'ADMITTED',
    ahead: 0,
  });
}

/** 대기열의 내 자리(spec 5 QueueStatus). ahead는 내 앞 사람 수이고 입장하면 0이다. */
export interface QueueStatus {
  status: 'WAITING' | 'ADMITTED';
  ahead: number;
}

/** account로 그 공연의 대기열에 줄을 선다(spec 6.17 POST). 200이어야 한다. 다른 사용자의 줄 서기를 브라우저 없이 만든다. */
export async function joinQueue(request: APIRequestContext, account: Account, performanceId: number): Promise<QueueStatus> {
  return join(request, account, await logIn(request, account), performanceId);
}

/** account가 그 공연의 줄에서 나가거나 입장을 반납한다(spec 6.17 DELETE). 204여야 한다. 앞사람이 좌석 선택을 마치고 나가는 것을 만든다. */
export async function leaveQueue(request: APIRequestContext, account: Account, performanceId: number): Promise<void> {
  await leave(request, account, await logIn(request, account), performanceId);
}

async function join(request: APIRequestContext, account: Account, token: string, performanceId: number): Promise<QueueStatus> {
  const response = await request.post(`/api/performances/${performanceId}/queue`, { headers: { Authorization: `Bearer ${token}` } });
  expect(response.status(), `${account.username}의 POST /api/performances/${performanceId}/queue`).toBe(200);
  return (await response.json()) as QueueStatus;
}

async function leave(request: APIRequestContext, account: Account, token: string, performanceId: number): Promise<void> {
  const response = await request.delete(`/api/performances/${performanceId}/queue`, { headers: { Authorization: `Bearer ${token}` } });
  expect(response.status(), `${account.username}의 DELETE /api/performances/${performanceId}/queue`).toBe(204);
}

/** 오류 응답의 상태와 code(spec 3.1). 성공이면 code는 null이다. */
export interface ApiOutcome {
  status: number;
  code: string | null;
}

/**
 * account로 줄을 서지 않고 좌석 묶음 선점(spec 6.4)을 보내 본다. 성공을 기대하지 않는다.
 * 줄을 건너뛴 선점이 거절되는지(R13) 실제 서버로 볼 때 쓴다. 선점을 만드는 준비에는 holdSeats(줄을 서서 입장한 뒤 선점)를 쓴다.
 */
export async function tryHoldWithoutQueue(
  request: APIRequestContext,
  account: Account,
  performanceId: number,
  seatIds: number[],
): Promise<ApiOutcome> {
  const token = await logIn(request, account);
  const response = await request.post('/api/holds', { headers: { Authorization: `Bearer ${token}` }, data: { performanceId, seatIds } });
  if (response.ok()) return { status: response.status(), code: null };
  // 백엔드가 아니라 중간 서버(개발 서버 프록시)가 준 오류는 본문이 JSON이 아닐 수 있다. 읽기 오류로 원인을 가리지 않고 상태만 돌려준다.
  const body = (await response.json().catch(() => ({}))) as { code?: string };
  return { status: response.status(), code: body.code ?? null };
}

/**
 * account가 줄을 서서 입장한 뒤(R13) 좌석 묶음 선점(spec 6.4)을 보내 본다. 성공을 기대하지 않는다.
 * 4석 한도(R2) 같은 선점 거절을 실제 서버로 볼 때 쓴다. 선점을 만드는 준비에는 holdSeats를 쓴다.
 */
export async function tryHoldSeats(
  request: APIRequestContext,
  account: Account,
  performanceId: number,
  seatIds: number[],
): Promise<ApiOutcome> {
  const token = await logIn(request, account);
  await admit(request, account, token, performanceId);
  const response = await request.post('/api/holds', { headers: { Authorization: `Bearer ${token}` }, data: { performanceId, seatIds } });
  if (response.ok()) return { status: response.status(), code: null };
  const body = (await response.json().catch(() => ({}))) as { code?: string };
  return { status: response.status(), code: body.code ?? null };
}

/** 줄이 생기는(입장 인원이 작은) 회차와 그 줄의 사람들 */
export interface CrowdedPerformance {
  performance: ChosenPerformance;
  /** 줄 선 순서대로 입장한 사용자. 입장 인원이 이 수만큼 찼다. */
  admitted: Account[];
  /** 입장 인원이 차서 기다렸던 사용자. 찾은 뒤 줄에서 나가 있다(다시 줄을 세우면 맨 뒤에 선다). */
  waited: Account;
}

/**
 * 줄이 생기는 회차를 화면의 순서(작품, 날짜, 시간)대로 찾는다. 남은 좌석이 minAvailable석 이상인 회차(작품 목록 API의 remainingSeats)마다 accounts를 한 명씩 차례로 줄 세워
 * 누군가 기다리면(WAITING) 그 회차다. 앞에 선 사람들은 입장한 채 두고 기다린 사람은 나가게 해, 다음에 줄 서는 사람이 맨 앞('다음 차례')이 된다.
 * 줄이 생기지 않은 회차는 모두 나가게 한다.
 * 입장 인원은 API에 나오지 않고 작품 제목·시드 값에 기대지 않으므로(결정 0613), k6처럼 줄을 세워 보아 안다(결정 0622). accounts가 n명이면 입장 인원이 n − 1 이하인 회차를 찾는다.
 */
export async function findCrowdedPerformance(
  request: APIRequestContext,
  accounts: Account[],
  minAvailable: number,
): Promise<CrowdedPerformance> {
  // 로그인은 사용자마다 한 번만 한다(비밀번호 확인이 무거워 회차마다 다시 하면 느리다).
  const tokens = new Map<Account, string>();
  for (const account of accounts) tokens.set(account, await logIn(request, account));
  const works = await listWorks(request);
  for (const work of works) {
    for (const [dateIndex, day] of performanceDays(work).entries()) {
      for (const [timeIndex, listed] of day.entries()) {
        if (listed.remainingSeats < minAvailable) continue;
        const admitted: Account[] = [];
        for (const account of accounts) {
          const status = await join(request, account, tokens.get(account)!, listed.id);
          if (status.status === 'ADMITTED') {
            admitted.push(account);
            continue;
          }
          await leave(request, account, tokens.get(account)!, listed.id);
          const availableSeats = await availableSeatsOf(request, listed.id);
          const performance = { id: listed.id, title: work.title, dateIndex, timeIndex, price: listed.price, availableSeats };
          return { performance, admitted, waited: account };
        }
        for (const account of admitted) await leave(request, account, tokens.get(account)!, listed.id);
      }
    }
  }
  throw new Error(`사용자 ${accounts.length}명을 줄 세워 줄이 생기는 공연이 없다(작품 ${works.length}개)`);
}

async function hold(
  request: APIRequestContext,
  account: Account,
  token: string,
  performanceId: number,
  seatIds: number[],
): Promise<number> {
  await admit(request, account, token, performanceId);
  const response = await request.post('/api/holds', {
    headers: { Authorization: `Bearer ${token}` },
    data: { performanceId, seatIds },
  });
  expect(response.status(), `${account.username}의 POST /api/holds`).toBe(201);
  const body = (await response.json()) as { id: number };
  return body.id;
}

/**
 * 회원가입 API(spec 6.11)로 새 계정을 만든다. 화면으로 가입하는 시나리오가 아니라 테스트 준비에 쓴다
 * (예: 긴 닉네임의 계정, 중복 시나리오에서 먼저 가입한 다른 사용자).
 */
export async function signUp(request: APIRequestContext, account: NewAccount): Promise<void> {
  const response = await request.post('/api/auth/signup', { data: account });
  expect(response.status(), `${account.username}의 POST /api/auth/signup`).toBe(201);
}

/** 로그인 API(spec 6.1)의 결과. 실패하면 닉네임은 null이다. */
export interface LogInResult {
  status: number;
  nickname: string | null;
}

/**
 * account의 아이디·비밀번호로 로그인 API(spec 6.1)를 불러 본다. 성공을 기대하지 않는다.
 * 화면에서 가입이 거절된 뒤 그 계정이 생기지 않았는지(401), 먼저 있던 계정이 그대로인지(200과 닉네임) 실제 서버로 확인할 때 쓴다.
 */
export async function tryLogIn(request: APIRequestContext, account: Account): Promise<LogInResult> {
  const response = await request.post('/api/auth/login', { data: { username: account.username, password: account.password } });
  if (!response.ok()) return { status: response.status(), nickname: null };
  const body = (await response.json()) as { nickname: string | null };
  return { status: response.status(), nickname: body.nickname };
}

/** 로그인 API(spec 6.1)로 액세스 토큰을 받는다. */
async function logIn(request: APIRequestContext, account: Account): Promise<string> {
  const response = await request.post('/api/auth/login', { data: account });
  expect(response.status(), `${account.username}의 POST /api/auth/login`).toBe(200);
  const body = (await response.json()) as { accessToken: string };
  return body.accessToken;
}

async function getJson<T>(request: APIRequestContext, path: string, token?: string): Promise<T> {
  const response = await request.get(path, token === undefined ? undefined : { headers: { Authorization: `Bearer ${token}` } });
  expect(response.status(), `GET ${path}`).toBe(200);
  return (await response.json()) as T;
}
