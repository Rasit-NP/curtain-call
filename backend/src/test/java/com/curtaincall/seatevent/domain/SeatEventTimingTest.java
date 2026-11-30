package com.curtaincall.seatevent.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 좌석 알림의 시각 규칙(R11, spec 6.16). 경계는 마지막 알림 뒤 1초, 연결 뒤 15초다. 명세 값을 그대로 쓴다. */
class SeatEventTimingTest {

    private static final Instant T = Instant.parse("2026-12-20T09:00:20Z");

    @Test
    @DisplayName("R11: 알림을 보낸 적이 없으면 바로 보낼 수 있다")
    void neverSentCanSend() {
        assertThat(SeatEventTiming.canSendAt(null, T)).isTrue();
        assertThat(SeatEventTiming.earliestSendAt(null, T)).isEqualTo(T);
    }

    @Test
    @DisplayName("R11: 마지막 알림 뒤 0.999초에는 보낼 수 없고, 1초와 그 뒤에는 보낼 수 있다")
    void oneSecondBoundary() {
        assertThat(SeatEventTiming.canSendAt(T, T)).isFalse();
        assertThat(SeatEventTiming.canSendAt(T, T.plusMillis(999))).isFalse();
        assertThat(SeatEventTiming.canSendAt(T, T.plusSeconds(1))).isTrue();
        assertThat(SeatEventTiming.canSendAt(T, T.plusMillis(1001))).isTrue();
    }

    @Test
    @DisplayName("R11: 보낼 수 있는 가장 이른 시각은 마지막 알림 + 1초이고, 이미 지났으면 지금이다")
    void earliestSendAt() {
        assertThat(SeatEventTiming.earliestSendAt(T, T.plusMillis(300))).isEqualTo(T.plusSeconds(1));
        assertThat(SeatEventTiming.earliestSendAt(T, T.plusSeconds(1))).isEqualTo(T.plusSeconds(1));
        assertThat(SeatEventTiming.earliestSendAt(T, T.plusSeconds(5))).isEqualTo(T.plusSeconds(5));
    }

    @Test
    @DisplayName("R11: 연결한 지 14.999초인 연결은 새 연결이고, 15초가 되면 새 연결이 아니다")
    void freshConnectionBoundary() {
        assertThat(SeatEventTiming.isFresh(T, T)).isTrue();
        assertThat(SeatEventTiming.isFresh(T, T.plusMillis(14_999))).isTrue();
        assertThat(SeatEventTiming.isFresh(T, T.plusSeconds(15))).isFalse();
        assertThat(SeatEventTiming.isFresh(T, T.plusSeconds(16))).isFalse();
    }

    @Test
    @DisplayName("R11: 간격 값은 명세와 같다(알림 1초, 새 연결 15초, 주석 줄 15초)")
    void intervalsMatchSpec() {
        assertThat(SeatEventTiming.MIN_INTERVAL).isEqualTo(Duration.ofSeconds(1));
        assertThat(SeatEventTiming.FRESH_CONNECTION).isEqualTo(Duration.ofSeconds(15));
        assertThat(SeatEventTiming.PING_INTERVAL).isEqualTo(Duration.ofSeconds(15));
    }
}
