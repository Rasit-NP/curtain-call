package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.time.Instant;
import java.util.List;
import java.util.Set;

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

        Reservation reservation = Reservation.of(hold, 60000L, judgedAt, NUMBER, 9L);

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

        assertThatThrownBy(() -> Reservation.of(active, 30000L, CREATED_AT, NUMBER, 9L)).isInstanceOf(IllegalStateException.class);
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

    @Test
    @DisplayName("R10: 예매를 선물하면 주인이 받는 사람으로 바뀌고 보낸 사람·선물한 시각이 남으며, 예매번호·금액·좌석·예매 시각·상태는 그대로다")
    void giftMovesOwnerAndRemembersSender() throws Exception {
        Reservation reservation = reservation(31L, List.of(101L, 104L));
        Instant reservedAt = reservation.getReservedAt();
        assertThat(reservation.isGifted()).isFalse();
        assertThat(reservation.getGiftedByUserId()).isNull();
        assertThat(reservation.getGiftedAt()).isNull();
        Instant giftedAt = CREATED_AT.plusSeconds(7200);

        reservation.giftTo(8L, giftedAt);

        assertThat(reservation.getUserId()).isEqualTo(8L);
        assertThat(reservation.getGiftedByUserId()).isEqualTo(7L);
        assertThat(reservation.getGiftedAt()).isEqualTo(giftedAt);
        assertThat(reservation.isGifted()).isTrue();
        assertThat(reservation.getSeatIds()).containsExactlyInAnyOrder(101L, 104L);
        assertThat(reservation.getAmount()).isEqualTo(60000L);
        assertThat(reservation.getReservationNumber()).isEqualTo(NUMBER);
        assertThat(reservation.getReservedAt()).isEqualTo(reservedAt);
        assertThat(reservation.getHoldId()).isEqualTo(31L);
        assertThat(reservation.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
    }

    @Test
    @DisplayName("R10: 선물받은 예매는 다시 선물할 수 없고(보낸 사람에게 돌려주기 포함), 바뀐 것이 없다")
    void giftedReservationCannotBeGiftedAgain() throws Exception {
        Reservation reservation = reservation(31L, List.of(101L));
        Instant giftedAt = CREATED_AT.plusSeconds(7200);
        reservation.giftTo(8L, giftedAt);

        assertThatThrownBy(() -> reservation.giftTo(9L, giftedAt.plusSeconds(1))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> reservation.giftTo(7L, giftedAt.plusSeconds(1))).isInstanceOf(IllegalStateException.class);
        assertThat(reservation.getUserId()).isEqualTo(8L);
        assertThat(reservation.getGiftedByUserId()).isEqualTo(7L);
        assertThat(reservation.getGiftedAt()).isEqualTo(giftedAt);
    }

    @Test
    @DisplayName("R10: 취소한 예매는 선물할 수 없고, 나에게는 선물할 수 없다(바뀐 것이 없다)")
    void canceledReservationAndSelfCannotBeGifted() throws Exception {
        Reservation canceled = reservation(31L, List.of(101L));
        canceled.cancel(CREATED_AT.plusSeconds(600));
        Reservation mine = reservation(32L, List.of(102L));

        assertThatThrownBy(() -> canceled.giftTo(8L, CREATED_AT.plusSeconds(700))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> mine.giftTo(7L, CREATED_AT.plusSeconds(700))).isInstanceOf(IllegalStateException.class);
        assertThat(canceled.getUserId()).isEqualTo(7L);
        assertThat(canceled.isGifted()).isFalse();
        assertThat(mine.getUserId()).isEqualTo(7L);
        assertThat(mine.isGifted()).isFalse();
        assertThat(mine.getGiftedAt()).isNull();
    }

    @Test
    @DisplayName("R9: 선물받은 예매도 받는 사람이 취소할 수 있다(취소 전이는 선물과 상관없다)")
    void giftedReservationCanBeCanceled() throws Exception {
        Reservation reservation = reservation(31L, List.of(101L));
        reservation.giftTo(8L, CREATED_AT.plusSeconds(700));

        reservation.cancel(CREATED_AT.plusSeconds(800));

        assertThat(reservation.isCanceled()).isTrue();
        assertThat(reservation.getUserId()).isEqualTo(8L);
        assertThat(reservation.getGiftedByUserId()).isEqualTo(7L);
    }

    // ---- 나눠 선물(R10, 결정 0661)과 나뉜 예매의 환불(R9, 결정 0662) ----

    @Test
    @DisplayName("R10: 4석 예매(120,000원)에서 2석을 나누면 받는 사람의 새 예매(60,000원, 같은 결제·공연·선점·예매 시각, 보낸 사람·선물한 시각, 원래 예매를 가리킴)가 생기고 원래 예매는 2석·60,000원으로 남는다")
    void splitOffMovesChosenSeatsAndAmount() throws Exception {
        Reservation original = saved(reservation(31L, List.of(101L, 102L, 103L, 104L)), 50L);
        Instant giftedAt = CREATED_AT.plusSeconds(3600);

        Reservation split = original.splitOff(Set.of(104L, 103L), 8L, giftedAt, "2026-1201-0000-0001");

        assertThat(split.getUserId()).isEqualTo(8L);
        assertThat(split.getGiftedByUserId()).isEqualTo(7L);
        assertThat(split.getGiftedAt()).isEqualTo(giftedAt);
        assertThat(split.isGifted()).isTrue();
        assertThat(split.isSplit()).isTrue();
        assertThat(split.getSplitFromReservationId()).isEqualTo(50L);
        assertThat(split.getPaymentId()).isEqualTo(9L);
        assertThat(split.getPerformanceId()).isEqualTo(30L);
        assertThat(split.getHoldId()).isEqualTo(31L);
        assertThat(split.getReservedAt()).isEqualTo(original.getReservedAt());
        assertThat(split.getReservationNumber()).isEqualTo("2026-1201-0000-0001");
        assertThat(split.getSeatIds()).containsExactlyInAnyOrder(103L, 104L);
        assertThat(split.getAmount()).isEqualTo(60000L);
        assertThat(split.getStatus()).isEqualTo(ReservationStatus.CONFIRMED);
        assertThat(split.getCancelDeclines()).isZero();

        assertThat(original.getSeatIds()).containsExactlyInAnyOrder(101L, 102L);
        assertThat(original.getAmount()).isEqualTo(60000L);
        assertThat(original.getUserId()).isEqualTo(7L);
        assertThat(original.isGifted()).isFalse();
        assertThat(original.isSplit()).isFalse();
        assertThat(original.getReservationNumber()).isEqualTo(NUMBER);
        assertThat(Reservation.confirmedSeatCount(List.of(original))).isEqualTo(2);
    }

    @Test
    @DisplayName("R10: 남은 좌석에서 다시 1석을 나누면 1석 가격(30,000원)이 옮겨지고, 금액 합은 처음 금액 그대로다")
    void splitOffAgainKeepsUnitPrice() throws Exception {
        Reservation original = saved(reservation(31L, List.of(101L, 102L, 103L)), 50L);
        Reservation first = original.splitOff(Set.of(103L), 8L, CREATED_AT.plusSeconds(100), "2026-1201-0000-0001");
        Reservation second = original.splitOff(Set.of(102L), 10L, CREATED_AT.plusSeconds(200), "2026-1201-0000-0002");

        assertThat(second.getAmount()).isEqualTo(30000L);
        assertThat(original.getAmount()).isEqualTo(30000L);
        assertThat(original.getAmount() + first.getAmount() + second.getAmount()).isEqualTo(90000L);
    }

    @Test
    @DisplayName("R10: 나눌 수 없는 경우는 예외다: 모든 좌석·빈 묶음·없는 좌석, 취소한 예매, 선물받은 예매(나눠 선물로 생긴 예매 포함), 지금 주인에게, 결제를 모르는 예매, 1석 가격으로 나누어떨어지지 않는 금액")
    void splitOffRejectsWhatMustNeverHappen() throws Exception {
        Reservation original = saved(reservation(31L, List.of(101L, 102L)), 50L);
        assertThatThrownBy(() -> original.splitOff(Set.of(101L, 102L), 8L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> original.splitOff(Set.of(), 8L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> original.splitOff(Set.of(109L), 8L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> original.splitOff(Set.of(101L), 7L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);
        assertThat(original.getSeatIds()).containsExactlyInAnyOrder(101L, 102L);
        assertThat(original.getAmount()).isEqualTo(60000L);

        Reservation three = saved(reservation(32L, List.of(201L, 202L, 203L)), 52L);
        Reservation split = saved(three.splitOff(Set.of(202L, 203L), 8L, CREATED_AT, "n2"), 57L);
        assertThatThrownBy(() -> three.splitOff(Set.of(201L), 10L, CREATED_AT, "n3"))
                .as("남은 좌석이 하나뿐이면 모든 좌석이다").isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> split.splitOff(Set.of(203L), 10L, CREATED_AT, "n4"))
                .as("나눠 선물로 생긴 예매는 선물받은 예매라 다시 나누지 않는다").isInstanceOf(IllegalStateException.class);

        Reservation gifted = saved(reservation(33L, List.of(301L, 302L)), 53L);
        gifted.giftTo(8L, CREATED_AT);
        assertThatThrownBy(() -> gifted.splitOff(Set.of(301L), 10L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);

        Reservation canceled = saved(reservation(34L, List.of(401L, 402L)), 54L);
        canceled.cancel(CREATED_AT);
        assertThatThrownBy(() -> canceled.splitOff(Set.of(401L), 8L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);

        Reservation unlinked = saved(reservation(35L, List.of(501L, 502L)), 55L);
        set(unlinked, "paymentId", null);
        assertThatThrownBy(() -> unlinked.splitOff(Set.of(501L), 8L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);
        unlinked.linkPayment(9L);
        assertThat(unlinked.splitOff(Set.of(501L), 8L, CREATED_AT, "n").getPaymentId()).isEqualTo(9L);

        Reservation odd = saved(reservation(36L, List.of(601L, 602L)), 56L);
        set(odd, "amount", 60001L);
        assertThatThrownBy(() -> odd.splitOff(Set.of(601L), 8L, CREATED_AT, "n")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("결제 잇기(되돌리기 호환): 비어 있으면 잇고, 같은 결제는 그대로, 다른 결제면 예외다")
    void linkPayment() throws Exception {
        Reservation reservation = saved(reservation(31L, List.of(101L)), 50L);
        reservation.linkPayment(9L);
        assertThat(reservation.getPaymentId()).isEqualTo(9L);
        assertThatThrownBy(() -> reservation.linkPayment(10L)).isInstanceOf(IllegalStateException.class);
        set(reservation, "paymentId", null);
        reservation.linkPayment(10L);
        assertThat(reservation.getPaymentId()).isEqualTo(10L);
    }

    @Test
    @DisplayName("R9: 토스 결제 취소 금액은 나뉜 적 없는 예매(금액 = 결제 금액)면 없음(전액), 나뉜 예매(원래 예매·나눠 선물로 생긴 예매 모두)면 그 예매의 금액이다")
    void refundAmount() throws Exception {
        Reservation original = saved(reservation(31L, List.of(101L, 102L, 103L, 104L)), 50L);
        assertThat(original.refundAmount(120000L)).isNull();

        Reservation split = saved(original.splitOff(Set.of(104L), 8L, CREATED_AT, "n"), 51L);
        assertThat(original.refundAmount(120000L)).isEqualTo(90000L);
        assertThat(split.refundAmount(120000L)).isEqualTo(30000L);
        assertThat(split.refundAmount(30000L)).as("금액이 결제 금액과 같으면 전액").isNull();
    }

    @Test
    @DisplayName("R9: 나눠 선물로 생긴 예매의 토스 멱등 키는 cancel-{결제 id}-r{예매 id}이고, 거절될 때마다 -2, -3을 붙인다. 원래 예매에는 이 키가 없다(결제의 키를 쓴다)")
    void splitCancelIdempotencyKey() throws Exception {
        Reservation original = saved(reservation(31L, List.of(101L, 102L)), 50L);
        Reservation split = saved(original.splitOff(Set.of(102L), 8L, CREATED_AT, "n"), 51L);

        assertThat(split.splitCancelIdempotencyKey()).isEqualTo("cancel-9-r51");
        split.recordCancelDecline();
        assertThat(split.getCancelDeclines()).isEqualTo(1);
        assertThat(split.splitCancelIdempotencyKey()).isEqualTo("cancel-9-r51-2");
        split.recordCancelDecline();
        assertThat(split.splitCancelIdempotencyKey()).isEqualTo("cancel-9-r51-3");
        assertThatThrownBy(original::splitCancelIdempotencyKey).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("R15: 입장 처리하면 입장 시각과 처리한 직원을 남기고 입장한 예매가 된다. 다시 입장 처리하거나 취소한 예매를 입장 처리하면 예외다")
    void checkInRecordsTimeAndStaff() throws Exception {
        Reservation reservation = saved(reservation(5L, List.of(101L, 102L)), 50L);
        assertThat(reservation.isCheckedIn()).isFalse();
        assertThat(reservation.getCheckedInAt()).isNull();
        Instant at = CREATED_AT.plusSeconds(3600);

        reservation.checkIn(77L, at);

        assertThat(reservation.isCheckedIn()).isTrue();
        assertThat(reservation.getCheckedInAt()).isEqualTo(at);
        assertThat(reservation.getCheckedInByUserId()).isEqualTo(77L);
        assertThatThrownBy(() -> reservation.checkIn(78L, at.plusSeconds(1))).isInstanceOf(IllegalStateException.class);
        assertThat(reservation.getCheckedInAt()).isEqualTo(at);
        assertThat(reservation.getCheckedInByUserId()).isEqualTo(77L);

        Reservation canceled = saved(reservation(6L, List.of(103L)), 51L);
        canceled.cancel(at);
        assertThatThrownBy(() -> canceled.checkIn(77L, at)).isInstanceOf(IllegalStateException.class);
        assertThat(canceled.isCheckedIn()).isFalse();
    }

    @Test
    @DisplayName("R9·R10·R15: 입장한 예매는 취소·통째 선물·나눠 선물하지 않는다(예외, 예매는 그대로)")
    void checkedInReservationCannotBeCanceledOrGifted() throws Exception {
        Reservation reservation = saved(reservation(5L, List.of(101L, 102L)), 50L);
        reservation.checkIn(77L, CREATED_AT.plusSeconds(3600));

        assertThatThrownBy(() -> reservation.cancel(CREATED_AT.plusSeconds(3601))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> reservation.giftTo(8L, CREATED_AT.plusSeconds(3601))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> reservation.splitOff(Set.of(102L), 8L, CREATED_AT.plusSeconds(3601), "2026-1201-1111-2222"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(reservation.isCanceled()).isFalse();
        assertThat(reservation.getUserId()).isEqualTo(7L);
        assertThat(reservation.getSeatIds()).containsExactlyInAnyOrder(101L, 102L);
    }

    /** 저장된 예매처럼 id를 넣는다(나눠 선물로 생긴 예매는 원래 예매의 id를 가리킨다). */
    private static Reservation saved(Reservation reservation, long id) throws Exception {
        set(reservation, "id", id);
        return reservation;
    }

    private static void set(Reservation reservation, String field, Object value) throws Exception {
        Field f = Reservation.class.getDeclaredField(field);
        f.setAccessible(true);
        f.set(reservation, value);
    }

    /** 결제된 선점(holdId, 좌석)으로 만든 예매(좌석당 30,000원). */
    private static Reservation reservation(long holdId, List<Long> seatIds) throws Exception {
        Hold hold = savedHold(holdId, seatIds);
        hold.pay(CREATED_AT.plusSeconds(60));
        return Reservation.of(hold, 30000L * seatIds.size(), CREATED_AT.plusSeconds(60), NUMBER, 9L);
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
