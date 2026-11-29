package com.curtaincall.reservation.application;

import java.util.List;

import com.curtaincall.performance.domain.Seat;
import com.curtaincall.reservation.domain.Cancellation;

/**
 * 예매 상세 응답(spec 5 {@code ReservationDetail})에 필요한 값. 예매 상세 화면(티켓 모양, spec 7.12)이 쓴다.
 *
 * @param reservation 예매와 공연(공연장·작품 포함), 내 좌석(row, number 오름차순). 내 예매 목록과 같은 값이다
 * @param cancellation 응답을 만들 때의 서버 시각으로 판정한 취소 가능 여부(R9)
 * @param seatMap 그 공연의 모든 좌석(row, number 오름차순). 위치만 응답에 쓰고 상태는 쓰지 않는다
 */
public record ReservationTicket(ReservationDetail reservation, Cancellation cancellation, List<Seat> seatMap) {
}
