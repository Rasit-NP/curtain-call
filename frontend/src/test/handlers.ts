import { http, HttpResponse } from 'msw';
import type { Hold, MyReservation, PerformanceDetail, PerformanceSummary, ReservationDetail, WorkSummary } from '../api/types';

// API별 MSW 핸들러. server.ts는 기본 핸들러를 두지 않으므로 테스트가 server.use(...)로 필요한 것만 더한다.

export const WORKS_PATH = '/api/works';
export const PERFORMANCE_DETAIL_PATH = '/api/performances/:performanceId';
export const HOLDS_PATH = '/api/holds';
export const HOLD_PATH = '/api/holds/:holdId';
export const PAYMENTS_PATH = '/api/payments';
export const PAYMENT_CONFIRM_PATH = '/api/payments/confirm';
export const RESERVATIONS_PATH = '/api/reservations';
export const RESERVATION_PATH = '/api/reservations/:reservationId';
export const RESERVATION_CANCEL_PATH = '/api/reservations/:reservationId/cancel';
export const RESERVATION_GIFT_PATH = '/api/reservations/:reservationId/gift';
export const STAFF_PERFORMANCES_PATH = '/api/staff/performances';
export const CHECK_INS_PATH = '/api/staff/performances/:performanceId/check-ins';

/** 오류 응답(spec 3.1의 ProblemDetail + code) */
export function problem(status: number, code: string) {
  return HttpResponse.json({ status, code }, { status, headers: { 'Content-Type': 'application/problem+json' } });
}

/** GET /api/works 작품별 공연 목록(공연 목록 화면이 부른다, spec 6장) */
export function worksHandler(works: WorkSummary[]) {
  return http.get(WORKS_PATH, () => HttpResponse.json(works));
}

/** GET /api/performances/{performanceId} 공연 상세와 좌석(spec 6.3). 다른 공연 번호면 서버처럼 404 NOT_FOUND를 준다. */
export function performanceDetailHandler(detail: PerformanceDetail) {
  return http.get(PERFORMANCE_DETAIL_PATH, ({ params }) =>
    params.performanceId === String(detail.id) ? HttpResponse.json(detail) : problem(404, 'NOT_FOUND'),
  );
}

/** POST /api/holds 선점 요청 본문(spec 6.4) */
export interface HoldRequestBody {
  performanceId: number;
  seatIds: number[];
}

/**
 * POST /api/holds 좌석 묶음 선점(spec 6.4). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED, 있으면 201과 hold를 준다.
 * 받은 요청 본문을 requests에 쌓아 테스트가 확인할 수 있게 한다.
 */
export function holdCreatedHandler(hold: Hold, requests: HoldRequestBody[] = []) {
  return http.post(HOLDS_PATH, async ({ request }) => {
    if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
    requests.push((await request.json()) as HoldRequestBody);
    return HttpResponse.json(hold, { status: 201 });
  });
}

/** GET /api/reservations 내 예매(spec 6.8, MyReservation[]). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED를 준다. */
export function reservationsHandler(reservations: MyReservation[]) {
  return http.get(RESERVATIONS_PATH, ({ request }) =>
    request.headers.get('Authorization') === null ? problem(401, 'AUTH_REQUIRED') : HttpResponse.json(reservations),
  );
}

/** GET /api/holds/{holdId} 내 선점 조회(spec 6.5). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED, 다른 선점 번호면 404 NOT_FOUND를 준다. */
export function holdHandler(hold: Hold) {
  return http.get(HOLD_PATH, ({ request, params }) => {
    if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
    return params.holdId === String(hold.id) ? HttpResponse.json(hold) : problem(404, 'NOT_FOUND');
  });
}

/**
 * DELETE /api/holds/{holdId} 내 선점 해제(spec 6.6). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED, 있으면 204를 준다.
 * 해제한 선점 번호를 released에 쌓아 테스트가 확인할 수 있게 한다.
 */
export function holdReleaseHandler(released: string[] = []) {
  return http.delete(HOLD_PATH, ({ request, params }) => {
    if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
    released.push(String(params.holdId));
    return new HttpResponse(null, { status: 204 });
  });
}

/** 받은 결제 준비·승인 요청: Idempotency-Key 헤더(보내지 않아야 한다, spec 6.7.1)와 JSON 본문 */
export interface PaymentRequestRecord {
  idempotencyKey: string | null;
  body: unknown;
}

/** 결제 준비·승인 핸들러의 공통 부분. 토큰이 없으면 서버처럼 401 AUTH_REQUIRED, 있으면 요청을 쌓고 respond의 응답을 준다. */
function paymentStepHandler(
  path: string,
  respond: () => Response | Promise<Response>,
  requests: PaymentRequestRecord[],
) {
  return http.post(path, async ({ request }) => {
    if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
    requests.push({ idempotencyKey: request.headers.get('Idempotency-Key'), body: await request.json() });
    return respond();
  });
}

/** POST /api/payments 결제 준비(spec 6.7). 요청 본문은 { holdId }다. */
export function preparePaymentHandler(
  respond: () => Response | Promise<Response>,
  requests: PaymentRequestRecord[] = [],
) {
  return paymentStepHandler(PAYMENTS_PATH, respond, requests);
}

/** POST /api/payments/confirm 결제 승인(spec 6.7). 요청 본문은 { orderId, paymentKey, amount }다. */
export function confirmPaymentHandler(
  respond: () => Response | Promise<Response>,
  requests: PaymentRequestRecord[] = [],
) {
  return paymentStepHandler(PAYMENT_CONFIRM_PATH, respond, requests);
}

/** GET /api/reservations/{reservationId} 내 예매 상세(spec 6.14). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED, 다른 예매 번호면 404 NOT_FOUND를 준다. */
export function reservationDetailHandler(detail: ReservationDetail) {
  return http.get(RESERVATION_PATH, ({ request, params }) => {
    if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
    return params.reservationId === String(detail.id) ? HttpResponse.json(detail) : problem(404, 'NOT_FOUND');
  });
}

/** 받은 예매 취소 요청: 예매 번호(경로), Authorization 헤더, 본문 */
export interface CancelRequestRecord {
  reservationId: string;
  authorization: string | null;
  body: string;
}

/**
 * POST /api/reservations/{reservationId}/cancel 예매 취소(spec 6.13). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED를 주고,
 * 있으면 받은 요청을 requests에 쌓은 뒤 respond가 만든 응답(기본은 204)을 돌려준다.
 */
export function cancelHandler(
  respond: () => Response | Promise<Response> = () => new HttpResponse(null, { status: 204 }),
  requests: CancelRequestRecord[] = [],
) {
  return http.post(RESERVATION_CANCEL_PATH, async ({ request, params }) => {
    const authorization = request.headers.get('Authorization');
    if (authorization === null) return problem(401, 'AUTH_REQUIRED');
    requests.push({ reservationId: String(params.reservationId), authorization, body: await request.text() });
    return respond();
  });
}

/** 받은 예매 선물 요청: 예매 번호(경로), Authorization·Content-Type 헤더, 본문(글자 그대로) */
export interface GiftRequestRecord {
  reservationId: string;
  authorization: string | null;
  contentType: string | null;
  body: string;
}

/**
 * POST /api/reservations/{reservationId}/gift 예매 선물(spec 6.15). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED를 주고,
 * 있으면 받은 요청을 requests에 쌓은 뒤 respond가 만든 응답(기본은 204)을 돌려준다.
 */
export function giftHandler(
  respond: () => Response | Promise<Response> = () => new HttpResponse(null, { status: 204 }),
  requests: GiftRequestRecord[] = [],
) {
  return http.post(RESERVATION_GIFT_PATH, async ({ request, params }) => {
    const authorization = request.headers.get('Authorization');
    if (authorization === null) return problem(401, 'AUTH_REQUIRED');
    requests.push({
      reservationId: String(params.reservationId),
      authorization,
      contentType: request.headers.get('Content-Type'),
      body: await request.text(),
    });
    return respond();
  });
}

export const QUEUE_PATH = '/api/performances/:performanceId/queue';

/** 받은 대기열 요청(spec 6.17): 메서드, 공연 번호(경로), Authorization 헤더 */
export interface QueueRequestRecord {
  method: 'POST' | 'GET' | 'DELETE';
  performanceId: string;
  authorization: string | null;
}

/** 대기열 요청별 응답. 차례로 응답하고 마지막 응답을 되풀이한다. */
export interface QueueResponses {
  /** POST 줄 서기. 기본은 바로 입장(ADMITTED) */
  join?: Array<() => Response | Promise<Response>>;
  /** GET 순서 확인. 기본은 404 NOT_FOUND(줄에 없음) */
  check?: Array<() => Response | Promise<Response>>;
  /** DELETE 나가기·반납. 기본은 204 */
  leave?: Array<() => Response | Promise<Response>>;
}

/** QueueStatus 200 응답(spec 5, 6.17) */
export function queueStatus(status: 'WAITING' | 'ADMITTED', ahead = 0) {
  return () => HttpResponse.json({ status, ahead: status === 'ADMITTED' ? 0 : ahead });
}

/**
 * /api/performances/{performanceId}/queue 대기열(spec 6.17). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED를 주고,
 * 있으면 받은 요청을 requests에 쌓은 뒤 메서드별 응답을 차례로 준다(마지막 응답을 되풀이).
 */
export function queueHandlers(responses: QueueResponses = {}, requests: QueueRequestRecord[] = []) {
  const sequences = {
    POST: responses.join ?? [queueStatus('ADMITTED')],
    GET: responses.check ?? [() => problem(404, 'NOT_FOUND')],
    DELETE: responses.leave ?? [() => new HttpResponse(null, { status: 204 })],
  };
  const counts = { POST: 0, GET: 0, DELETE: 0 };
  const handle = (method: QueueRequestRecord['method']) =>
    ({ request, params }: { request: Request; params: Record<string, string | readonly string[] | undefined> }) => {
      const authorization = request.headers.get('Authorization');
      if (authorization === null) return problem(401, 'AUTH_REQUIRED');
      requests.push({ method, performanceId: String(params.performanceId), authorization });
      const sequence = sequences[method];
      const respond = sequence[Math.min(counts[method], sequence.length - 1)];
      counts[method] += 1;
      return respond();
    };
  return [http.post(QUEUE_PATH, handle('POST')), http.get(QUEUE_PATH, handle('GET')), http.delete(QUEUE_PATH, handle('DELETE'))];
}

/** GET /api/staff/performances 입장 처리할 회차(spec 6.18). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED를 준다. */
export function staffPerformancesHandler(performances: PerformanceSummary[]) {
  return http.get(STAFF_PERFORMANCES_PATH, ({ request }) => {
    if (request.headers.get('Authorization') === null) return problem(401, 'AUTH_REQUIRED');
    return HttpResponse.json(performances);
  });
}

/** 받은 입장 처리 요청: 회차 id(경로), Authorization 헤더, 본문(JSON) */
export interface CheckInRequestRecord {
  performanceId: string;
  authorization: string | null;
  body: unknown;
}

/**
 * POST /api/staff/performances/{performanceId}/check-ins 입장 처리(spec 6.18). 토큰이 없으면 서버처럼 401 AUTH_REQUIRED를 주고,
 * 있으면 받은 요청을 requests에 쌓은 뒤 respond가 만든 응답을 돌려준다.
 */
export function checkInHandler(
  respond: (body: unknown) => Response | Promise<Response>,
  requests: CheckInRequestRecord[] = [],
) {
  return http.post(CHECK_INS_PATH, async ({ request, params }) => {
    const authorization = request.headers.get('Authorization');
    if (authorization === null) return problem(401, 'AUTH_REQUIRED');
    const body: unknown = await request.json();
    requests.push({ performanceId: String(params.performanceId), authorization, body });
    return respond(body);
  });
}

/** 덧붙임 항목이 있는 오류 응답(spec 6.18의 WRONG_PERFORMANCE·ALREADY_CHECKED_IN) */
export function problemWith(status: number, code: string, extra: Record<string, unknown>) {
  return HttpResponse.json({ status, code, ...extra }, { status, headers: { 'Content-Type': 'application/problem+json' } });
}
