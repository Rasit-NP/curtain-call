package com.curtaincall.seatevent.application;

import java.util.List;
import java.util.StringJoiner;

/**
 * 좌석 알림 응답(text/event-stream)에 쓰는 SSE 덩어리(spec 6.16). 덩어리마다 끝에 빈 줄이 있다. 이벤트에 id는 없다(이어 받기 없음).
 */
public final class SeatEventFrames {

    /** 연결하자마자 보내는 주석 줄. */
    public static final String CONNECTED = ": connected\n\n";

    /** 연결한 뒤 15초마다 보내는 주석 줄. */
    public static final String PING = ": ping\n\n";

    /** 공연이 시작했다(R7). data가 빈 객체인 것은 SSE가 data 줄이 없는 이벤트를 화면에 전하지 않기 때문이다. */
    public static final String STARTED = "event: started\ndata: {}\n\n";

    private SeatEventFrames() {
    }

    /** seats 이벤트: {@code {"seats":[{"id":102,"status":"HELD"}]}}. 좌석은 받은 순서대로 쓴다(부르는 쪽이 좌석 순서로 정렬한다). */
    public static String seats(List<SeatState> seats) {
        StringJoiner items = new StringJoiner(",", "event: seats\ndata: {\"seats\":[", "]}\n\n");
        for (SeatState seat : seats) {
            items.add("{\"id\":" + seat.id() + ",\"status\":\"" + seat.status().name() + "\"}");
        }
        return items.toString();
    }
}
