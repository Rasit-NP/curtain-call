package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.hold.domain.Hold;
import com.curtaincall.hold.domain.HoldLimit;

/**
 * 예매는 결제된 선점으로만 만들고, 선점의 좌석 묶음을 그대로 옮긴다(spec 2.1, 2.3). 취소가 승인되면 CANCELED와 취소 시각을 갖고(R9),
 * 취소한 예매의 좌석은 보유 좌석 수(R2)에 넣지 않는다(spec 2.2). 스프링 컨텍스트 없이 만든다.
 */
class ReservationTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final String NUMBER = "2026-1201-4839-2071";

    @Test
    @DisplayName("결제된 선점으로 만든 예매는 선점의 사용자·공연·좌석 묶음과 금액·예매 시각을 가진다")
    void reservationCopiesPaidHold() throws Exception {
        Hold hold = savedHold(31L, List.of(101L, 104L));
        Instant judgedAt = CREATED_AT.plusSeconds(180);
        hold.pay(judgedAt);

        Reservation reservation = Reservation.of(hold, 60000L, judgedAt, NUMBER);

        assertThat(reservation.getUserId()).isEqualTo(7L);
        assertThat(reservation.getPerformanceId()).isEqualTo(30L);
        assertThat(reservation.getHoldId()).isEqualTo(31L);
        assertThat(reservation.getSeatIds()).containsExactlyInAnyOrder(101L, 104L);
        assertThat(reservation.getAmount()).isEqualTo(60000L);
        assertThat(reservation.getReservedAt()).isEqualTo(judgedAt);
        assertThat(reservation.getReservationNumber()).isEqualTo(NUMBER);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(reservation.isCanceled()).isFalse();
        assertThat(reservation.getCanceledAt()).isNull();
    }

    @Test
    @DisplayName("결제되지 않은 선점(ACTIVE)으로는 예매를 만들 수 없다")
    void onlyPaidHoldMakesReservation() throws Exception {
        Hold active = savedHold(31L, List.of(101L));

        assertThatThrownBy(() -> Reservation.of(active, 30000L, CREATED_AT, NUMBER)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("R9: 취소하면 CANCELED가 되고 취소 시각을 가지며, 이미 취소한 예매는 다시 취소할 수 없다")
    void cancelMakesReservationCanceled() throws Exception {
        Reservation reservation = reservation(31L, List.of(101L, 104L));
        Instant canceledAt = CREATED_AT.plusSeconds(3600);

        reservation.cancel(canceledAt);

        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CANCELED);
        assertThat(reservation.isCanceled()).isTrue();
        assertThat(reservation.getCanceledAt()).isEqualTo(canceledAt);
        // 취소는 좌석·금액·예매번호를 바꾸지 않는다(취소한 예매도 지우지 않는다, spec 2.1).
        assertThat(reservation.getSeatIds()).containsExactlyInAnyOrder(101L, 104L);
        assertThat(reservation.getAmount()).isEqualTo(60000L);
        assertThat(reservation.getReservationNumber()).isEqualTo(NUMBER);
        assertThatThrownBy(() -> reservation.cancel(canceledAt.plusSeconds(1))).isInstanceOf(IllegalStateException.class);
        assertThat(reservation.getCanceledAt()).isEqualTo(canceledAt);
    }

    @Test
    @DisplayName("R2: 취소한 예매의 좌석은 보유 좌석 수에 넣지 않는다(예매 2석을 취소했으면 4석을 허용한다)")
    void canceledReservationSeatsDoNotCount() throws Exception {
        Reservation canceled = reservation(31L, List.of(101L, 102L));
        canceled.cancel(CREATED_AT.plusSeconds(600));
        Reservation confirmed = reservation(32L, List.of(103L));

        assertThat(Reservation.confirmedSeatCount(List.of(canceled))).isZero();
        assertThat(HoldLimit.allows(HoldLimit.ownedSeatCount(List.of(), Reservation.confirmedSeatCount(List.of(canceled)), CREATED_AT), 4))
                .isTrue();
        // 취소하지 않은 예매는 센다: 예매 1석이 남았으면 3석까지다.
        assertThat(Reservation.confirmedSeatCount(List.of(canceled, confirmed))).isEqualTo(1);
        assertThat(Reservation.confirmedSeatCount(List.of(reservation(33L, List.of(104L, 105L)), confirmed))).isEqualTo(3);
        assertThat(Reservation.confirmedSeatCount(List.of())).isZero();
        assertThat(HoldLimit.allows(HoldLimit.ownedSeatCount(List.of(), Reservation.confirmedSeatCount(List.of(canceled, confirmed)), CREATED_AT), 4))
                .isFalse();
    }

    /** 결제된 선점(holdId, 좌석)으로 만든 예매(좌석당 30,000원). */
    private static Reservation reservation(long holdId, List<Long> seatIds) throws Exception {
        Hold hold = savedHold(holdId, seatIds);
        hold.pay(CREATED_AT.plusSeconds(60));
        return Reservation.of(hold, 30000L * seatIds.size(), CREATED_AT.plusSeconds(60), NUMBER);
    }

    /** 저장된 선점처럼 id를 넣는다(예매는 선점 id를 가진다). */
    private static Hold savedHold(long id, List<Long> seatIds) throws Exception {
        Hold hold = Hold.create(7L, 30L, seatIds, CREATED_AT);
        Field idField = Hold.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(hold, id);
        return hold;
    }
}
