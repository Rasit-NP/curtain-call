package com.curtaincall.checkin.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import com.curtaincall.performance.domain.PerformanceSchedule;

/**
 * 입장 가능 시간(R15, spec 2.2·2.7): 공연 {@code startsAt}의 한국 날짜 0시 ≤ 현재 시각 &lt; 다음 날 0시(한국 시간). 시작 시각과 관계없이 날짜로만 정하고,
 * 공연이 시작해도 그날이면 입장 가능 시간이다. 시연에서 그날 공연을 예매하고 바로 입장 처리해 볼 수 있게 사람이 정한 시간이다(결정 0700의 5번).
 * 서버·CI의 시간대(UTC 등)와 관계없이 한국 날짜로 센다.
 */
public final class CheckInWindow {

    /** 날짜를 세는 시간대. 공연 주기 생성과 같은 한국 시간이다. */
    public static final ZoneId ZONE = PerformanceSchedule.ZONE;

    private CheckInWindow() {
    }

    /** 현재 시각 now가 startsAt인 공연의 입장 가능 시간인지: 둘의 한국 날짜가 같다. */
    public static boolean isOpen(Instant startsAt, Instant now) {
        return LocalDate.ofInstant(startsAt, ZONE).equals(LocalDate.ofInstant(now, ZONE));
    }

    /** now의 한국 날짜 0시. 지금 입장 가능 시간인 공연은 시작 시각이 [{@link #dayStart}, {@link #nextDayStart}) 안에 있다. */
    public static Instant dayStart(Instant now) {
        return LocalDate.ofInstant(now, ZONE).atStartOfDay(ZONE).toInstant();
    }

    /** now의 한국 날짜 다음 날 0시. */
    public static Instant nextDayStart(Instant now) {
        return LocalDate.ofInstant(now, ZONE).plusDays(1).atStartOfDay(ZONE).toInstant();
    }
}
