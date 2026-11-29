import { apiRequest } from './client';
import type { Reservation, ReservationDetail } from './types';

/**
 * 내 예매 목록(GET /api/reservations, spec 6.8). 최신순(reservedAt 내림차순)이다. 취소한 예매는 오지 않는다.
 * 로그인이 필요한 API이므로 저장된 토큰을 붙인다(auth: true, R6).
 */
export function getMyReservations(): Promise<Reservation[]> {
  return apiRequest<Reservation[]>('/api/reservations', { auth: true });
}

/**
 * 내 예매 상세(GET /api/reservations/{reservationId}, spec 6.14). 로그인이 필요한 API이므로 토큰을 붙인다(auth: true, R6).
 * reservationId는 화면 주소에서 받은 그대로 넘긴다. 경로 한 칸으로만 들어가도록 인코딩한다(getHold와 같다).
 * 없는 예매, 다른 사용자의 예매, 취소한 예매는 404 NOT_FOUND다.
 */
export function getReservation(reservationId: string): Promise<ReservationDetail> {
  return apiRequest<ReservationDetail>(`/api/reservations/${encodeURIComponent(reservationId)}`, { auth: true });
}

/**
 * 내 예매 전체를 취소한다(POST /api/reservations/{reservationId}/cancel, spec 6.13, R9). 본문은 없고 204가 성공이다.
 * 로그인이 필요한 API이므로 토큰을 붙인다(auth: true, R6). 멱등 키는 없다. 이미 취소한 예매를 다시 취소해도 환불 없이 204다.
 * 이 함수는 자동으로 다시 보내지 않는다. 다시 보낼지는 사용자가 정한다(spec 7.12).
 */
export function cancelReservation(reservationId: number): Promise<void> {
  return apiRequest<void>(`/api/reservations/${reservationId}/cancel`, { method: 'POST', auth: true });
}
