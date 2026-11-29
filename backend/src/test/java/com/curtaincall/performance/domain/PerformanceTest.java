package com.curtaincall.performance.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** R7: 현재 시각이 공연 startsAt과 같거나 이후면 시작한 공연이다(spec 2.2). 스프링 컨텍스트 없이 엔티티만 만든다. */
class PerformanceTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private final Performance performance = new Performance(new Work("시작 판정 작품", null), new Venue("판정홀"), STARTS_AT, 30000);

    @Test
    @DisplayName("R7: 시작 1초 전에는 시작하지 않은 공연이다")
    void notStartedOneSecondBefore() {
        assertThat(performance.hasStartedAt(STARTS_AT.minusSeconds(1))).isFalse();
    }

    @Test
    @DisplayName("R7: 시작 1나노초 전에도 시작하지 않은 공연이다")
    void notStartedOneNanosecondBefore() {
        assertThat(performance.hasStartedAt(STARTS_AT.minusNanos(1))).isFalse();
    }

    @Test
    @DisplayName("R7: 현재 시각이 시작 시각과 같으면 시작한 공연이다")
    void startedAtStartsAt() {
        assertThat(performance.hasStartedAt(STARTS_AT)).isTrue();
    }

    @Test
    @DisplayName("R7: 시작 시각 뒤에는 시작한 공연이다")
    void startedAfterStartsAt() {
        assertThat(performance.hasStartedAt(STARTS_AT.plusNanos(1))).isTrue();
        assertThat(performance.hasStartedAt(STARTS_AT.plus(Duration.ofDays(365)))).isTrue();
    }

    @Test
    @DisplayName("R7: 한참 전에는 시작하지 않은 공연이다")
    void notStartedLongBefore() {
        assertThat(performance.hasStartedAt(STARTS_AT.minus(Duration.ofDays(365)))).isFalse();
    }
}
