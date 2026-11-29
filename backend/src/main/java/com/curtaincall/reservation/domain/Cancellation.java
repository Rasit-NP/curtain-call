package com.curtaincall.reservation.domain;

import java.time.Duration;
import java.time.Instant;

import com.curtaincall.performance.domain.Performance;

/**
 * 예매 취소 가능 여부(R9, spec 2.2 '취소 마감'·'취소 가능 여부'). 예매 상세의 {@code cancellation}(spec 5)이고, 예매 취소(spec 6.13)가 같은 판정으로 거절한다.
 *
 * <ul>
 *   <li>{@link #AVAILABLE}: 현재 시각 &lt; 시작 20분 전. 앱(API)으로 취소할 수 있다.</li>
 *   <li>{@link #ON_SITE}: 시작 20분 전 ≤ 현재 시각 &lt; 시작. 현장에서만 취소할 수 있다(API는 409 CANCEL_DEADLINE_PASSED).</li>
 *   <li>{@link #CLOSED}: 시작 ≤ 현재 시각. 시작한 공연이라 취소할 수 없다(API는 409 PERFORMANCE_STARTED, R7).</li>
 * </ul>
 *
 * <p>경계는 R3·R7처럼 '같거나 이후'다. 시작 판정은 R7의 판정 한 곳({@link Performance#hasStartedAt})을 쓴다(결정 0233).
 * 현재 시각은 호출하는 쪽이 한 요청 안에서 한 번 읽은 값을 넘긴다.
 */
public enum Cancellation {
    AVAILABLE,
    ON_SITE,
    CLOSED;

    /** R9: 시작 20분 전부터는 앱으로 취소할 수 없다. */
    public static final Duration DEADLINE_BEFORE_START = Duration.ofMinutes(20);

    /** 현재 시각 now에 공연 performance의 예매를 취소할 수 있는지. */
    public static Cancellation at(Performance performance, Instant now) {
        if (performance.hasStartedAt(now)) {
            return CLOSED;
        }
        Instant deadline = performance.getStartsAt().minus(DEADLINE_BEFORE_START);
        return now.isBefore(deadline) ? AVAILABLE : ON_SITE;
    }
}
