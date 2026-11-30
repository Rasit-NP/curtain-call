package com.curtaincall.seatevent.domain;

import java.util.Collection;

/**
 * 좌석의 저장 상태나 holdId를 바꾸는 트랜잭션(선점, 결제 승인, 해제, 취소 승인)이 같은 트랜잭션 안에서 부른다(spec 2.4, R11).
 * 구현(seatevent.infra.PgSeatChangeNotifier)은 PostgreSQL NOTIFY를 보내므로, 트랜잭션이 커밋되어야 좌석 알림에 전해지고 되돌려지면 전해지지 않는다.
 */
public interface SeatChangeNotifier {

    /** 이 트랜잭션에서 공연 performanceId의 좌석 seatIds를 바꿨다. seatIds가 비어 있으면 아무것도 보내지 않는다. */
    void seatsChanged(long performanceId, Collection<Long> seatIds);
}
