package com.curtaincall.checkin.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 입장 가능 시간(R15, spec 2.2·2.7): 공연 startsAt의 한국 날짜 0시 ≤ 현재 시각 &lt; 다음 날 0시. 경계 값은 구현의 상수를 쓰지 않고 한국 시간을 UTC로 옮겨 적는다
 * (한국 0시 = 전날 UTC 15시). CI는 UTC에서 돌므로 UTC 날짜와 한국 날짜가 다른 회차를 함께 본다.
 */
class CheckInWindowTest {

    /** 한국 시간 2026-12-20 19:00 공연. */
    private static final Instant EVENING = Instant.parse("2026-12-20T10:00:00Z");
    /** 한국 시간 2026-12-20 0시. */
    private static final Instant DAY_START = Instant.parse("2026-12-19T15:00:00Z");
    /** 한국 시간 2026-12-21 0시. */
    private static final Instant NEXT_DAY_START = Instant.parse("2026-12-20T15:00:00Z");
    private static final Duration MS = Duration.ofMillis(1);

    @Test
    @DisplayName("R15: 공연 당일 한국 0시 1ms 전은 입장 가능 시간이 아니고, 0시부터다")
    void opensAtKoreanMidnight() {
        assertThat(CheckInWindow.isOpen(EVENING, DAY_START.minus(MS))).isFalse();
        assertThat(CheckInWindow.isOpen(EVENING, DAY_START)).isTrue();
    }

    @Test
    @DisplayName("R15: 다음 날 한국 0시 1ms 전까지 입장 가능 시간이고, 다음 날 0시부터 아니다(공연이 시작한 뒤에도 그날이면 연다)")
    void closesAtNextKoreanMidnight() {
        assertThat(CheckInWindow.isOpen(EVENING, EVENING)).isTrue();
        assertThat(CheckInWindow.isOpen(EVENING, EVENING.plus(Duration.ofHours(1)))).isTrue();
        assertThat(CheckInWindow.isOpen(EVENING, NEXT_DAY_START.minus(MS))).isTrue();
        assertThat(CheckInWindow.isOpen(EVENING, NEXT_DAY_START)).isFalse();
    }

    @Test
    @DisplayName("R15: UTC 날짜와 한국 날짜가 다른 회차(한국 12월 21일 0시 30분 = UTC 12월 20일 15시 30분)는 한국 날짜(21일)로 판정한다")
    void judgesByKoreanDateNotUtcDate() {
        Instant earlyMorning = Instant.parse("2026-12-20T15:30:00Z");
        // 같은 UTC 날짜(20일)지만 한국 날짜는 20일이다.
        assertThat(CheckInWindow.isOpen(earlyMorning, Instant.parse("2026-12-20T14:59:59.999Z"))).isFalse();
        assertThat(CheckInWindow.isOpen(earlyMorning, NEXT_DAY_START)).isTrue();
        assertThat(CheckInWindow.isOpen(earlyMorning, Instant.parse("2026-12-21T14:59:59.999Z"))).isTrue();
        assertThat(CheckInWindow.isOpen(earlyMorning, Instant.parse("2026-12-21T15:00:00Z"))).isFalse();
    }

    @Test
    @DisplayName("R15: 회차 목록의 하루는 지금의 한국 날짜 0시부터 다음 날 0시 전까지다(0시 정각도 그날)")
    void dayBoundsAreKoreanDay() {
        assertThat(CheckInWindow.dayStart(DAY_START)).isEqualTo(DAY_START);
        assertThat(CheckInWindow.nextDayStart(DAY_START)).isEqualTo(NEXT_DAY_START);
        assertThat(CheckInWindow.dayStart(NEXT_DAY_START.minus(MS))).isEqualTo(DAY_START);
        assertThat(CheckInWindow.nextDayStart(NEXT_DAY_START.minus(MS))).isEqualTo(NEXT_DAY_START);
        assertThat(CheckInWindow.dayStart(NEXT_DAY_START)).isEqualTo(NEXT_DAY_START);
    }
}
