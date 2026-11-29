package com.curtaincall.performance.api;

import com.curtaincall.performance.domain.Seat;

/**
 * spec 5 {@code SeatPlace}. {@code Seat}에서 status를 뺀 좌석 위치다. 예매 상세의 seatMap(spec 6.14)이 쓴다.
 * 다른 사용자가 산 좌석을 보여 줄 필요가 없으므로 상태를 담지 않는다. 격자 위치는 {@link SeatResponse}와 같다.
 */
public record SeatPlaceResponse(long id, String row, int number, int gridRow, int gridColumn) {

    public static SeatPlaceResponse from(Seat seat) {
        return new SeatPlaceResponse(seat.getId(), seat.getRow(), seat.getNumber(), seat.getGridRow(), seat.getGridColumn());
    }
}
