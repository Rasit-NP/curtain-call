import { apiRequest } from './client';
import type { MyReservation, ReservationDetail } from './types';

/**
 * 내 예매 목록(GET /api/reservations, spec 6.8). 최신순(reservedAt 내림차순)이다. 취소한 예매와 선물한 예매는 오지 않고,
 * 선물받은 예매는 giftedBy에 보낸 사람의 닉네임이 있다(R10). 로그인이 필요한 API이므로 저장된 토큰을 붙인다(auth: true, R6).
 */
export function getMyReservations(): Promise<MyReservation[]> {
  return apiRequest<MyReservation[]>('/api/reservations', { auth: true });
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
 * 내 예매를 취소한다(POST /api/reservations/{reservationId}/cancel, spec 6.13, R9). 본문은 { seatIds }이고 204가 성공이다.
 * seatIds는 확인 창이 보여 준 이 예매의 좌석 id다. 고르는 값이 아니라 확인용이라, 그사이 다른 창에서 예매가 바뀌었으면(나눠 선물 등)
 * 서버가 409 RESERVATION_CHANGED로 거절하고 환불하지 않는다(결정 0664의 2·12번).
 * 로그인이 필요한 API이므로 토큰을 붙인다(auth: true, R6). 멱등 키는 없다. 이미 취소한 예매를 같은 좌석으로 다시 취소해도 환불 없이 204다.
 * 이 함수는 자동으로 다시 보내지 않는다. 다시 보낼지는 사용자가 정한다(spec 7.12).
 */
export function cancelReservation(reservationId: number, seatIds: number[]): Promise<void> {
  return apiRequest<void>(`/api/reservations/${reservationId}/cancel`, { method: 'POST', body: { seatIds }, auth: true });
}

/**
 * 내 예매의 좌석을 골라 다른 사용자에게 선물한다(POST /api/reservations/{reservationId}/gift, spec 6.15, R10). 본문은 { recipientNickname, seatIds }이고 204가 성공이다.
 * seatIds가 이 예매의 모든 좌석이면 통째 선물, 일부면 나눠 선물이다. 화면은 늘 seatIds를 담아, 다른 창에서 먼저 나뉜 예매를 지난 좌석으로 넘기지 않는다(결정 0664의 9번).
 * 로그인이 필요한 API이므로 토큰을 붙인다(auth: true, R6). 멱등 키는 없다. 같은 받는 분·같은 좌석으로 다시 보내면 다시 옮기거나 나누지 않고 204다.
 * 예매 번호는 예매 상세 응답의 숫자 id라 경로 한 칸이다(cancelReservation과 같다). 받는 분 닉네임은 받은 그대로 보낸다(NFC로 바꾸는 것은 화면이 한다).
 * 이 함수는 자동으로 다시 보내지 않는다. 다시 보낼지는 사용자가 정한다(spec 7.12).
 */
export function giftReservation(reservationId: number, recipientNickname: string, seatIds: number[]): Promise<void> {
  return apiRequest<void>(`/api/reservations/${reservationId}/gift`, {
    method: 'POST',
    body: { recipientNickname, seatIds },
    auth: true,
  });
}
