package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 예매·결제 테이블의 DB 제약(spec 2.1, 2.3, 결정 0140, 0370, 0410). 잠금(결정 0100, 0361)이 막는 일을 응용 코드가 놓쳐도 DB가 한 번 더 막는지 SQL로 직접 넣어 확인한다.
 */
class ReservationSchemaTest extends IntegrationTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    private long thirdHold;
    private long user;
    private long performance;
    private long seat;
    private long firstHold;
    private long secondHold;

    @BeforeEach
    void createHolds() {
        user = testUsers.create("schema-user", "schema-password");
        long venue = performances.createVenue("제약홀");
        performance = performances.createPerformance("제약 공연", venue, Instant.parse("2026-12-20T10:00:00Z"), 30000);
        seat = performances.addSeat(performance, "A", 1, 1, 1);
        firstHold = holds.insertHold(user, performance, "PAID", AT, AT.plusSeconds(300));
        secondHold = holds.insertHold(user, performance, "PAID", AT, AT.plusSeconds(300));
        thirdHold = holds.insertHold(user, performance, "PAID", AT, AT.plusSeconds(300));
    }

    @Test
    @DisplayName("한 선점으로 예매는 하나만 만들 수 있다")
    void oneReservationPerHold() {
        payments.insertReservation(user, performance, firstHold, 30000, AT);

        assertThatThrownBy(() -> payments.insertReservation(user, performance, firstHold, 30000, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("한 좌석은 예매 하나에만 들어간다(같은 좌석을 두 번 팔 수 없다)")
    void oneReservationPerSeat() {
        long first = payments.insertReservation(user, performance, firstHold, 30000, AT);
        long second = payments.insertReservation(user, performance, secondHold, 30000, AT);
        payments.insertReservationSeat(first, seat);

        assertThatThrownBy(() -> payments.insertReservationSeat(second, seat)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("결제는 SUCCEEDED일 때만 예매가 있고 FAILED이면 없다. 정해진 상태(SUCCEEDED·FAILED·REFUNDED) 밖의 값은 쓸 수 없다")
    void paymentHasReservationOnlyWhenSucceeded() {
        long reservation = payments.insertReservation(user, performance, firstHold, 30000, AT);

        assertThatCode(() -> payments.insertPayment(user, firstHold, 30000, "SUCCEEDED", reservation, AT)).doesNotThrowAnyException();
        assertThatCode(() -> payments.insertPayment(user, secondHold, 30000, "FAILED", null, AT)).doesNotThrowAnyException();
        assertThatThrownBy(() -> payments.insertPayment(user, secondHold, 30000, "SUCCEEDED", null, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.insertPayment(user, secondHold, 30000, "FAILED", reservation, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.insertPayment(user, secondHold, 30000, "PENDING", null, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("예매 하나에 승인된 결제는 하나다")
    void oneSucceededPaymentPerReservation() {
        long reservation = payments.insertReservation(user, performance, firstHold, 30000, AT);
        payments.insertPayment(user, firstHold, 30000, "SUCCEEDED", reservation, AT);

        assertThatThrownBy(() -> payments.insertPayment(user, firstHold, 30000, "SUCCEEDED", reservation, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("좌석 하나는 취소하지 않은 예매 하나에만 들어간다(DB 제약). 취소한 예매의 좌석은 새 예매에 들어갈 수 있다")
    void seatBelongsToOneConfirmedReservation() {
        long first = payments.insertReservation(user, performance, firstHold, 30000, AT);
        long second = payments.insertReservation(user, performance, secondHold, 30000, AT);
        long third = payments.insertReservation(user, performance, thirdHold, 30000, AT);
        payments.insertReservationSeat(first, seat);
        assertThatThrownBy(() -> payments.insertReservationSeat(second, seat)).isInstanceOf(DataIntegrityViolationException.class);

        payments.updateReservationStatus(first, "CANCELED", AT.plusSeconds(60));

        assertThatCode(() -> payments.insertReservationSeat(second, seat)).doesNotThrowAnyException();
        assertThatThrownBy(() -> payments.insertReservationSeat(third, seat)).isInstanceOf(DataIntegrityViolationException.class);
        // 취소한 예매를 되살리면 같은 좌석이 취소하지 않은 예매 둘에 들어가므로 DB가 막는다(예매 좌석 행의 상태는 예매를 따라 바뀐다).
        assertThatThrownBy(() -> payments.updateReservationStatus(first, "CONFIRMED", null)).isInstanceOf(DataIntegrityViolationException.class);
        payments.updateReservationStatus(second, "CANCELED", AT.plusSeconds(120));
        assertThatCode(() -> payments.updateReservationStatus(first, "CONFIRMED", null)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("예매번호는 모든 예매(취소한 예매 포함)에서 유일하고 YYYY-MMDD-NNNN-NNNN 형식만 쓸 수 있다")
    void reservationNumberIsUniqueAndFormatted() {
        long first = payments.insertReservation(user, performance, firstHold, 30000, AT, "2026-1201-1111-2222");
        payments.updateReservationStatus(first, "CANCELED", AT.plusSeconds(60));

        assertThatThrownBy(() -> payments.insertReservation(user, performance, secondHold, 30000, AT, "2026-1201-1111-2222"))
                .isInstanceOf(DataIntegrityViolationException.class);
        for (String malformed : new String[] {"20261201-1111-2222", "2026-1201-1111-222", "2026-1201-1111-22222", "2026-1201-1111-222a",
                "2026-1201-1111-2222 ", ""}) {
            assertThatThrownBy(() -> payments.insertReservation(user, performance, secondHold, 30000, AT, malformed))
                    .as("예매번호 '%s'", malformed)
                    .isInstanceOf(DataIntegrityViolationException.class);
        }
        assertThatCode(() -> payments.insertReservation(user, performance, secondHold, 30000, AT, "2026-1201-1111-2223"))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("예매 상태는 CONFIRMED·CANCELED만 쓸 수 있고, 취소 시각은 CANCELED일 때만 있다")
    void reservationStatusAndCanceledAt() {
        long reservation = payments.insertReservation(user, performance, firstHold, 30000, AT);

        assertThatThrownBy(() -> payments.updateReservationStatus(reservation, "CANCELED", null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.updateReservationStatus(reservation, "CONFIRMED", AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.updateReservationStatus(reservation, "REFUNDED", AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatCode(() -> payments.updateReservationStatus(reservation, "CANCELED", AT)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("선물한 예매만 보낸 사람과 선물한 시각을 함께 갖고, 선물하지 않은 예매는 둘 다 없다. 보낸 사람은 지금 주인과 다르고 있는 사용자여야 한다(#110)")
    void giftColumnsGoTogether() {
        long recipient = testUsers.create("schema-recipient", "schema-password");
        long reservation = payments.insertReservation(user, performance, firstHold, 30000, AT);
        assertThat(payments.reservationGiftedBy(reservation)).isNull();
        assertThat(payments.reservationGiftedAt(reservation)).isNull();

        assertThatThrownBy(() -> payments.updateReservationGift(reservation, recipient, user, null))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.updateReservationGift(reservation, recipient, null, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.updateReservationGift(reservation, user, user, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> payments.updateReservationGift(reservation, recipient, recipient + user + 1000, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatCode(() -> payments.updateReservationGift(reservation, recipient, user, AT)).doesNotThrowAnyException();
        assertThat(payments.reservationGiftedBy(reservation)).isEqualTo(user);
    }

    @Test
    @DisplayName("환불한 결제(REFUNDED)는 승인된 결제처럼 예매가 있어야 한다")
    void refundedPaymentHasReservation() {
        long reservation = payments.insertReservation(user, performance, firstHold, 30000, AT);

        assertThatThrownBy(() -> payments.insertPayment(user, firstHold, 30000, "REFUNDED", null, AT))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatCode(() -> payments.insertPayment(user, firstHold, 30000, "REFUNDED", reservation, AT)).doesNotThrowAnyException();
    }
}
