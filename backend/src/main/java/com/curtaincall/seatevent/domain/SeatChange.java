package com.curtaincall.seatevent.domain;

import java.util.List;

/**
 * 좌석을 바꾼 트랜잭션이 보내는 알림의 내용(spec 2.4, 결정 0441): 바꾼 좌석의 공연 id와 좌석 id. 상태는 담지 않는다(보낼 때 DB에서 다시 읽는다).
 * PostgreSQL NOTIFY(채널 {@code seat_changes})의 내용은 이것의 JSON {@code {"performanceId":1,"seatIds":[101,104]}}이다.
 */
public record SeatChange(long performanceId, List<Long> seatIds) {

    /** NOTIFY 채널 이름. */
    public static final String CHANNEL = "seat_changes";

    public SeatChange {
        seatIds = List.copyOf(seatIds);
    }
}
