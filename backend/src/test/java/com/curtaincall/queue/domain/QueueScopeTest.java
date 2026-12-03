package com.curtaincall.queue.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 대기열 동작의 판정 값(spec 2.6): 명세의 시간 값과 키 청소 시각. 판정 자체는 Redis 스크립트라 통합 테스트(QueueApiTest)가 본다. */
class QueueScopeTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");

    @Test
    @DisplayName("R13·R12: 입장은 5분, 무응답은 2분이다(명세 값)")
    void specDurations() {
        assertThat(QueueScope.ADMISSION_DURATION).isEqualTo(Duration.ofMinutes(5));
        assertThat(QueueScope.IDLE_LIMIT).isEqualTo(Duration.ofMinutes(2));
    }

    @Test
    @DisplayName("R12: 키는 공연 시작 + 1시간에 지운다: 남은 시간은 현재 시각부터 센다")
    void cleanupIsOneHourAfterStart() {
        assertThat(scopeAt(STARTS_AT.minus(Duration.ofDays(1))).timeToCleanup()).isEqualTo(Duration.ofHours(25));
        assertThat(scopeAt(STARTS_AT).timeToCleanup()).isEqualTo(Duration.ofHours(1));
        assertThat(scopeAt(STARTS_AT.plus(Duration.ofHours(1)).minusMillis(2)).timeToCleanup()).isEqualTo(Duration.ofMillis(2));
    }

    @Test
    @DisplayName("R12: 공연 시작 + 1시간이 지난 뒤(나가기만 온다)에는 남은 시간이 1ms다(Redis는 0 이하의 수명을 받지 않는다)")
    void cleanupIsAtLeastOneMillisecond() {
        assertThat(scopeAt(STARTS_AT.plus(Duration.ofHours(1)).minusMillis(1)).timeToCleanup()).isEqualTo(Duration.ofMillis(1));
        assertThat(scopeAt(STARTS_AT.plus(Duration.ofHours(1))).timeToCleanup()).isEqualTo(Duration.ofMillis(1));
        assertThat(scopeAt(STARTS_AT.plus(Duration.ofDays(3))).timeToCleanup()).isEqualTo(Duration.ofMillis(1));
    }

    @Test
    @DisplayName("R12: 입장한 자리는 내 앞 사람 수가 0이고, 내 앞 사람 수는 음수일 수 없다")
    void positionInvariants() {
        assertThat(QueuePosition.admitted()).isEqualTo(new QueuePosition(QueueState.ADMITTED, 0));
        assertThat(QueuePosition.waiting(0)).isEqualTo(new QueuePosition(QueueState.WAITING, 0));
        assertThatThrownBy(() -> new QueuePosition(QueueState.ADMITTED, 1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> QueuePosition.waiting(-1)).isInstanceOf(IllegalArgumentException.class);
    }

    private static QueueScope scopeAt(Instant now) {
        return new QueueScope(1, 2, now, STARTS_AT);
    }
}
