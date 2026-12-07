package com.curtaincall.checkin.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.checkin.domain.TicketCheck.Verdict;
import com.curtaincall.hold.domain.Hold;
import com.curtaincall.reservation.domain.Reservation;

/**
 * 입장 처리의 표 조건 판정 순서(R15, spec 6.18의 7~10번): 예전 QR 코드 → 취소한 예매 → 다른 회차의 표 → 이미 입장 → 입장. 두 조건이 겹친 표마다 앞의 것이다.
 * 예매는 저장한 것처럼 입장 코드를 넣어 만든다(DB 기본값).
 */
class TicketCheckTest {

    private static final Instant PAID_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final long PERFORMANCE = 30L;
    private static final long OTHER_PERFORMANCE = 31L;
    private static final String CODE = "CC1-0123456789ABCDEF0123456789ABCDEF";
    private static final String OLD_CODE = "CC1-FEDCBA9876543210FEDCBA9876543210";

    @Test
    @DisplayName("R15: 고른 회차의 입장하지 않은 표는 입장 코드로도 예매번호로도 입장할 수 있다")
    void admitsValidTicket() throws Exception {
        Reservation ticket = ticket();
        assertThat(TicketCheck.judge(ticket, CODE, PERFORMANCE)).isEqualTo(Verdict.ADMIT);
        assertThat(TicketCheck.judge(ticket, null, PERFORMANCE)).isEqualTo(Verdict.ADMIT);
    }

    @Test
    @DisplayName("R15: 찍은 입장 코드가 잠근 뒤의 입장 코드와 다르면(찾은 뒤 선물이 바꿈) 예전 QR 코드다. 취소·다른 회차·이미 입장보다 먼저다")
    void replacedComesFirst() throws Exception {
        Reservation ticket = ticket();
        assertThat(TicketCheck.judge(ticket, OLD_CODE, PERFORMANCE)).isEqualTo(Verdict.REPLACED);
        ticket.checkIn(9L, PAID_AT.plusSeconds(120));
        assertThat(TicketCheck.judge(ticket, OLD_CODE, OTHER_PERFORMANCE)).isEqualTo(Verdict.REPLACED);
        Reservation canceled = ticket();
        canceled.cancel(PAID_AT.plusSeconds(60));
        assertThat(TicketCheck.judge(canceled, OLD_CODE, PERFORMANCE)).isEqualTo(Verdict.REPLACED);
    }

    @Test
    @DisplayName("R15: 취소한 예매는 다른 회차의 표보다 먼저 취소한 예매다(예매번호로 찾아도 같다)")
    void canceledBeforeWrongPerformance() throws Exception {
        Reservation canceled = ticket();
        canceled.cancel(PAID_AT.plusSeconds(60));
        assertThat(TicketCheck.judge(canceled, CODE, PERFORMANCE)).isEqualTo(Verdict.CANCELED);
        assertThat(TicketCheck.judge(canceled, CODE, OTHER_PERFORMANCE)).isEqualTo(Verdict.CANCELED);
        assertThat(TicketCheck.judge(canceled, null, OTHER_PERFORMANCE)).isEqualTo(Verdict.CANCELED);
    }

    @Test
    @DisplayName("R15: 이미 입장한 다른 회차의 표는 다른 회차의 표이고, 고른 회차에서 이미 입장한 표는 이미 입장이다")
    void wrongPerformanceBeforeAlreadyCheckedIn() throws Exception {
        Reservation ticket = ticket();
        assertThat(TicketCheck.judge(ticket, CODE, OTHER_PERFORMANCE)).isEqualTo(Verdict.WRONG_PERFORMANCE);
        ticket.checkIn(9L, PAID_AT.plusSeconds(120));
        assertThat(TicketCheck.judge(ticket, CODE, OTHER_PERFORMANCE)).isEqualTo(Verdict.WRONG_PERFORMANCE);
        assertThat(TicketCheck.judge(ticket, CODE, PERFORMANCE)).isEqualTo(Verdict.ALREADY_CHECKED_IN);
        assertThat(TicketCheck.judge(ticket, null, PERFORMANCE)).isEqualTo(Verdict.ALREADY_CHECKED_IN);
    }

    /** 회차 PERFORMANCE의 결제된 예매(A1·A2). 입장 코드는 저장한 것처럼 CODE다. */
    private static Reservation ticket() throws Exception {
        Hold hold = Hold.create(7L, PERFORMANCE, List.of(101L, 102L), PAID_AT);
        Field holdId = Hold.class.getDeclaredField("id");
        holdId.setAccessible(true);
        holdId.set(hold, 5L);
        hold.pay(PAID_AT);
        Reservation reservation = Reservation.of(hold, 60000L, PAID_AT, "2026-1201-4839-2071", 9L);
        Field entryCode = Reservation.class.getDeclaredField("entryCode");
        entryCode.setAccessible(true);
        entryCode.set(reservation, CODE);
        return reservation;
    }
}
