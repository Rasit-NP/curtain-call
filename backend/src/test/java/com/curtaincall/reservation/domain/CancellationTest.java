package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.Venue;
import com.curtaincall.performance.domain.Work;

/**
 * R9 취소 마감과 예매 상세의 cancellation(spec 2.2). 시작 20분 전과 같은 시각부터 ON_SITE, 시작 시각과 같은 시각부터 CLOSED다(R3·R7처럼 '같거나 이후').
 * 19:00(한국 시간) 공연이면 18:39:59까지 AVAILABLE, 18:40:00부터 18:59:59까지 ON_SITE, 19:00:00부터 CLOSED다. 스프링 컨텍스트 없이 만든다.
 */
class CancellationTest {

    /** 한국 시간 2026-12-20 19:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R9: 시작 20분 전부터는 앱으로 취소할 수 없다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration DEADLINE = Duration.ofMinutes(20);

    private final Performance performance = new Performance(new Work("취소 판정 작품", null), new Venue("판정홀"), STARTS_AT, 30000);

    @Test
    @DisplayName("R9: 시작 20분 1초 전에는 AVAILABLE(취소할 수 있음)로 판정한다(한참 전 포함)")
    void availableUntilOneSecondBeforeDeadline() {
        assertThat(Cancellation.at(performance, STARTS_AT.minus(DEADLINE).minusSeconds(1))).isEqualTo(Cancellation.AVAILABLE);
        assertThat(Cancellation.at(performance, STARTS_AT.minus(Duration.ofDays(30)))).isEqualTo(Cancellation.AVAILABLE);
    }

    @Test
    @DisplayName("R9: 시작 20분 전과 같은 시각부터 시작 1초 전까지는 ON_SITE, 시작 시각과 그 뒤는 CLOSED로 판정한다")
    void onSiteFromDeadlineAndClosedFromStart() {
        assertThat(Cancellation.at(performance, STARTS_AT.minus(DEADLINE))).isEqualTo(Cancellation.ON_SITE);
        assertThat(Cancellation.at(performance, STARTS_AT.minus(Duration.ofMinutes(10)))).isEqualTo(Cancellation.ON_SITE);
        assertThat(Cancellation.at(performance, STARTS_AT.minusSeconds(1))).isEqualTo(Cancellation.ON_SITE);
        assertThat(Cancellation.at(performance, STARTS_AT)).isEqualTo(Cancellation.CLOSED);
        assertThat(Cancellation.at(performance, STARTS_AT.plusSeconds(1))).isEqualTo(Cancellation.CLOSED);
        assertThat(Cancellation.at(performance, STARTS_AT.plus(Duration.ofDays(1)))).isEqualTo(Cancellation.CLOSED);
    }
}
