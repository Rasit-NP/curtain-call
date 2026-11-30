package com.curtaincall.seatevent.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.performance.domain.SeatStatus;

/** 좌석 알림 응답의 SSE 덩어리(spec 6.16의 예와 같은 글자). */
class SeatEventFramesTest {

    @Test
    @DisplayName("주석 줄과 started 이벤트는 명세의 예와 같다(끝에 빈 줄, id 없음)")
    void fixedFrames() {
        assertThat(SeatEventFrames.CONNECTED).isEqualTo(": connected\n\n");
        assertThat(SeatEventFrames.PING).isEqualTo(": ping\n\n");
        assertThat(SeatEventFrames.STARTED).isEqualTo("event: started\ndata: {}\n\n");
    }

    @Test
    @DisplayName("R11: seats 이벤트의 data는 좌석 id와 API 상태만 받은 순서대로 담는다")
    void seatsFrame() {
        String frame = SeatEventFrames.seats(List.of(
                new SeatState(102, "A", 2, SeatStatus.HELD, Instant.parse("2026-12-20T09:05:20Z")),
                new SeatState(103, "A", 3, SeatStatus.SOLD, null)));

        assertThat(frame).isEqualTo(
                "event: seats\ndata: {\"seats\":[{\"id\":102,\"status\":\"HELD\"},{\"id\":103,\"status\":\"SOLD\"}]}\n\n");
    }

    @Test
    @DisplayName("R11: 좌석 하나의 seats 이벤트")
    void singleSeatFrame() {
        assertThat(SeatEventFrames.seats(List.of(new SeatState(7, "B", 1, SeatStatus.AVAILABLE, null))))
                .isEqualTo("event: seats\ndata: {\"seats\":[{\"id\":7,\"status\":\"AVAILABLE\"}]}\n\n");
    }
}
