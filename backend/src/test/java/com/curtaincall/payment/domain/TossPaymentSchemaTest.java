package com.curtaincall.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 토스 결제의 결제(주문) 행 제약(spec 2.1, 2.3, 6.7.1, 결정 0572, 마이그레이션 V12). 서비스가 지키는 모양을 DB도 막는지 SQL로 직접 넣어 본다.
 * 토스로 바꾸기 전의 결제(예전 결제)는 주문 번호 없이 그대로 넣을 수 있어야 한다. 직전 배포로 되돌린 백엔드도 그 모양으로 결제를 넣는다(결정 0580).
 */
class TossPaymentSchemaTest extends IntegrationTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final String BODY = "{\"paymentId\":1}";

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long alice;
    private long performance;
    private long hold;
    private long reservation;

    @BeforeEach
    void createRows() {
        alice = testUsers.create("alice", "alice-password");
        long venue = performances.createVenue("스키마홀");
        performance = performances.createPerformance("스키마 공연", venue, Instant.parse("2026-12-20T10:00:00Z"), 30000, null);
        hold = holds.insertHold(alice, performance, "PAID", AT, AT.plusSeconds(300));
        reservation = payments.insertReservation(alice, performance, hold, 30000, AT);
    }

    @Test
    @DisplayName("예전 결제(주문 번호·결제 키·저장한 응답 없음)는 SUCCEEDED·FAILED·REFUNDED로 그대로 넣을 수 있다")
    void legacyPaymentsStillFit() {
        assertThatCode(() -> payments.insertPayment(alice, hold, 30000, "SUCCEEDED", reservation, AT)).doesNotThrowAnyException();
        assertThatCode(() -> payments.insertPayment(alice, hold, 30000, "FAILED", null, AT)).doesNotThrowAnyException();
        long other = holds.insertHold(alice, performance, "PAID", AT, AT.plusSeconds(300));
        long otherReservation = payments.insertReservation(alice, performance, other, 30000, AT);
        assertThatCode(() -> payments.insertPayment(alice, other, 30000, "REFUNDED", otherReservation, AT)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("결제 상태는 READY·SUCCEEDED·FAILED·CLOSED·REFUNDED이고, READY·CLOSED는 주문 번호가 있는 토스 결제만이다")
    void statusesAndOrderId() {
        assertThatCode(() -> insert(ready("order-ready"))).doesNotThrowAnyException();
        assertThatCode(() -> insert(ready("order-closed").with("status", "CLOSED"))).doesNotThrowAnyException();
        assertThatCode(() -> insert(stored(ready("order-closed-stored").with("status", "CLOSED"), 409))).doesNotThrowAnyException();

        assertRejected(ready("order-paying").with("status", "PAYING"));
        assertRejected(ready(null));
        assertRejected(ready(null).with("status", "CLOSED"));
    }

    @Test
    @DisplayName("주문 번호는 모든 결제에서 하나뿐이다")
    void orderIdIsUnique() {
        insert(ready("order-1"));

        assertRejected(ready("order-1"));
        assertThatCode(() -> insert(ready("ORDER-1"))).as("대소문자를 구분한다(받은 문자열 그대로)").doesNotThrowAnyException();
    }

    @Test
    @DisplayName("결제 키와 승인 시각은 함께 있고, 승인된 토스 결제(SUCCEEDED·REFUNDED)에는 꼭 있으며 그 밖의 결제에는 없다")
    void paymentKeyOnlyForApprovedTossPayments() {
        assertThatCode(() -> insert(approved("order-ok", reservation))).doesNotThrowAnyException();

        long other = holds.insertHold(alice, performance, "PAID", AT, AT.plusSeconds(300));
        long otherReservation = payments.insertReservation(alice, performance, other, 30000, AT);
        assertRejected(approved("order-no-key", otherReservation).with("payment_key", null).with("approved_at", null));
        assertRejected(approved("order-no-approved-at", otherReservation).with("approved_at", null));
        assertRejected(approved("order-no-key-only", otherReservation).with("payment_key", null));
        assertRejected(stored(ready("order-ready-with-key"), 404).with("payment_key", "key").with("approved_at", ts(AT)));
        assertRejected(stored(ready("order-failed-with-key").with("status", "FAILED"), 402).with("payment_key", "key").with("approved_at", ts(AT)));
        assertRejected(legacy("SUCCEEDED", otherReservation).with("payment_key", "key").with("approved_at", ts(AT)));
    }

    @Test
    @DisplayName("저장한 응답(승인 요청의 결제 키·금액, 상태 코드, 본문)은 함께 있거나 함께 없고, 201·402·404·409만, 토스 결제에만 저장한다")
    void storedResponseShape() {
        assertThatCode(() -> insert(stored(ready("order-404"), 404))).doesNotThrowAnyException();
        assertThatCode(() -> insert(stored(ready("order-409"), 409))).doesNotThrowAnyException();
        assertThatCode(() -> insert(stored(ready("order-402").with("status", "FAILED"), 402))).doesNotThrowAnyException();

        assertRejected(stored(ready("order-no-body"), 404).with("response_body", null));
        assertRejected(stored(ready("order-no-status"), 404).with("response_status", null));
        assertRejected(stored(ready("order-no-key"), 404).with("confirm_payment_key", null));
        assertRejected(stored(ready("order-no-amount"), 404).with("confirm_amount", null));
        for (int status : new int[] {200, 400, 500, 502}) {
            assertRejected(stored(ready("order-status-" + status), status));
        }
        long other = holds.insertHold(alice, performance, "PAID", AT, AT.plusSeconds(300));
        long otherReservation = payments.insertReservation(alice, performance, other, 30000, AT);
        assertRejected(stored(legacy("SUCCEEDED", otherReservation), 201));
    }

    @Test
    @DisplayName("승인·거절·환불된 토스 결제(SUCCEEDED·FAILED·REFUNDED)에는 저장한 응답이 꼭 있다(같은 주문 번호로 다시 보내면 그 응답을 준다)")
    void decidedTossPaymentsHaveStoredResponse() {
        assertRejected(ready("order-failed").with("status", "FAILED"));
        assertRejected(approved("order-succeeded", reservation).with("confirm_payment_key", null).with("confirm_amount", null)
                .with("response_status", null).with("response_body", null));
    }

    @Test
    @DisplayName("결과를 모르는 주문을 찾는 부분 인덱스가 READY인 결제에 있다(주문 정리, spec 6.7.4)")
    void readyIndexExists() {
        String definition = jdbcTemplate.queryForObject(
                "SELECT indexdef FROM pg_indexes WHERE tablename = 'payments' AND indexname = 'ix_payments_ready_hold'", String.class);

        assertThat(definition).contains("(hold_id)").contains("WHERE").contains("'READY'");
    }

    private Row ready(@Nullable String orderId) {
        return new Row()
                .with("user_id", alice)
                .with("hold_id", hold)
                .with("order_id", orderId)
                .with("amount", 30000L)
                .with("status", "READY")
                .with("created_at", ts(AT));
    }

    private Row approved(String orderId, long reservationId) {
        return stored(ready(orderId), 201)
                .with("status", "SUCCEEDED")
                .with("reservation_id", reservationId)
                .with("payment_key", "tgen_" + orderId)
                .with("approved_at", ts(AT));
    }

    private Row legacy(String status, @Nullable Long reservationId) {
        return ready(null).with("status", status).with("reservation_id", reservationId);
    }

    private static Row stored(Row row, int status) {
        return row.with("confirm_payment_key", "tgen_key")
                .with("confirm_amount", 30000L)
                .with("response_status", status)
                .with("response_body", BODY);
    }

    private static Timestamp ts(Instant instant) {
        return Timestamp.from(instant);
    }

    private void insert(Row row) {
        String columns = String.join(", ", row.values.keySet());
        String marks = row.values.keySet().stream().map(c -> "?").collect(Collectors.joining(", "));
        jdbcTemplate.update("INSERT INTO payments (" + columns + ") VALUES (" + marks + ")", row.values.values().toArray());
    }

    private void assertRejected(Row row) {
        assertThatThrownBy(() -> insert(row)).as("%s", row.values).isInstanceOf(DataIntegrityViolationException.class);
    }

    /** payments 행 하나의 열 값(넣는 순서 그대로). */
    private static final class Row {

        private final Map<String, @Nullable Object> values = new LinkedHashMap<>();

        Row with(String column, @Nullable Object value) {
            Row copy = new Row();
            copy.values.putAll(values);
            copy.values.put(column, value);
            return copy;
        }
    }
}
