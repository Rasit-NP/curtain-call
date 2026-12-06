package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.checkin.api.CheckInRequest;
import com.curtaincall.performance.api.PerformanceSummaryResponse;
import com.curtaincall.performance.api.SeatPlaceResponse;
import com.curtaincall.performance.api.SeatRefResponse;
import com.curtaincall.reservation.api.ReservationDetailResponse;

/** 입장 코드를 로그에 남을 수 있는 문자열(DTO의 toString)에서 가린다(R14, spec 2.7). 스프링 웹 로그로 보는 것은 EntryCodeLoggingTest. */
class EntryCodeMaskTest {

    private static final String CODE = "CC1-0123456789ABCDEF0123456789ABCDEF";

    @Test
    @DisplayName("R14: 우리 모양의 입장 코드는 CC1-만 남기고, 다른 글자는 아무것도 남기지 않으며, null은 null이다")
    void mask() {
        assertThat(EntryCodeMask.mask(CODE)).isEqualTo("CC1-…");
        assertThat(EntryCodeMask.mask("secret-made-up")).isEqualTo("…");
        assertThat(EntryCodeMask.mask("CC1")).isEqualTo("…");
        assertThat(EntryCodeMask.mask("")).isEqualTo("…");
        assertThat(EntryCodeMask.mask(null)).isEqualTo("null");
    }

    @Test
    @DisplayName("R14: 입장 처리 요청의 toString은 입장 코드를 가리고 예매번호는 그대로 둔다")
    void checkInRequestHidesEntryCode() {
        assertThat(new CheckInRequest(CODE, null).toString())
                .isEqualTo("CheckInRequest[entryCode=CC1-…, reservationNumber=null]")
                .doesNotContain("0123456789ABCDEF");
        assertThat(new CheckInRequest(null, "2026-1201-4839-2071").toString())
                .isEqualTo("CheckInRequest[entryCode=null, reservationNumber=2026-1201-4839-2071]");
    }

    @Test
    @DisplayName("R14: 예매 상세 응답의 toString은 입장 코드를 가리고 나머지 항목은 그대로 둔다")
    void reservationDetailHidesEntryCode() {
        Instant startsAt = Instant.parse("2026-12-01T12:00:00Z");
        ReservationDetailResponse detail = new ReservationDetailResponse(7, "2026-1201-4839-2071",
                new PerformanceSummaryResponse(3, "공연", "홀", startsAt, 30000, null), List.of(new SeatRefResponse(5, "A", 1)), 30000,
                Instant.parse("2026-11-30T00:00:00Z"), Cancellation.AVAILABLE, List.of(new SeatPlaceResponse(5, "A", 1, 1, 1)), "바다", true, CODE,
                Instant.parse("2026-12-01T11:30:00Z"));

        assertThat(detail.toString())
                .doesNotContain("0123456789ABCDEF")
                .contains("entryCode=CC1-…", "id=7", "reservationNumber=2026-1201-4839-2071", "amount=30000", "giftedBy=바다", "splittable=true",
                        "cancellation=AVAILABLE", "checkedInAt=2026-12-01T11:30:00Z", "SeatRefResponse[id=5", "SeatPlaceResponse[id=5");
    }
}
