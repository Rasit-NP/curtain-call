package com.curtaincall.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 통합 테스트가 예매·결제의 DB 상태를 SQL로 직접 본다. 결제·예매는 API({@link PaymentRequests})로 만들고, 결과를 응답과 함께 DB 최종 상태로 확인한다.
 */
public class TestPayments {

    private final JdbcTemplate jdbcTemplate;
    /** SQL로 직접 넣는 예매의 예매번호 뒤 8자리. 테스트마다 테이블을 비우지만 JVM 안에서 계속 늘려 쓰므로 언제나 겹치지 않는다. */
    private final AtomicInteger reservationNumberSequence = new AtomicInteger();

    public TestPayments(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 모든 예매 행의 수. */
    public int countReservations() {
        return count("SELECT count(*) FROM reservations");
    }

    /** 선점으로 만든 예매의 수. */
    public int countReservationsOf(long holdId) {
        return count("SELECT count(*) FROM reservations WHERE hold_id = ?", holdId);
    }

    /** 예매의 좌석(좌석 id 오름차순). */
    public List<Long> reservationSeatIds(long reservationId) {
        return jdbcTemplate.queryForList(
                "SELECT seat_id FROM reservation_seats WHERE reservation_id = ? ORDER BY seat_id", Long.class, reservationId);
    }

    /** 예매 행 하나(user_id, performance_id, hold_id, amount, reserved_at, status, canceled_at, reservation_number, gifted_by_user_id, gifted_at). */
    public Map<String, Object> reservation(long reservationId) {
        return jdbcTemplate.queryForMap("""
                SELECT user_id, performance_id, hold_id, amount, reserved_at, status, canceled_at, reservation_number, gifted_by_user_id, gifted_at
                FROM reservations WHERE id = ?""", reservationId);
    }

    /** 예매를 지금 가진 사용자(user_id, 선물하면 받는 사람, R10). */
    public long reservationOwner(long reservationId) {
        Long owner = jdbcTemplate.queryForObject("SELECT user_id FROM reservations WHERE id = ?", Long.class, reservationId);
        if (owner == null) {
            throw new IllegalStateException("예매가 없다: " + reservationId);
        }
        return owner;
    }

    /** 예매를 선물한 사용자(R10). 선물하지 않았으면 null. */
    public @Nullable Long reservationGiftedBy(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT gifted_by_user_id FROM reservations WHERE id = ?", Long.class, reservationId);
    }

    /** 예매를 선물한 시각(R10). 선물하지 않았으면 null. */
    public @Nullable Timestamp reservationGiftedAt(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT gifted_at FROM reservations WHERE id = ?", Timestamp.class, reservationId);
    }

    /** 예매 행의 주인·보낸 사람·선물한 시각을 SQL로 직접 바꾼다(스키마 제약 테스트용). */
    public void updateReservationGift(long reservationId, long userId, @Nullable Long giftedByUserId, @Nullable Instant giftedAt) {
        jdbcTemplate.update("UPDATE reservations SET user_id = ?, gifted_by_user_id = ?, gifted_at = ? WHERE id = ?",
                userId, giftedByUserId, giftedAt == null ? null : Timestamp.from(giftedAt), reservationId);
    }

    /**
     * 예매를 산 결제의 id. 예매의 결제(payment_id)가 비어 있으면(직전 판 백엔드·SQL로 넣은 예매) 결제의 reservation_id로 찾는다(V14).
     * 나눠 선물로 생긴 예매도 원래 예매와 같은 결제다.
     */
    public long paymentIdOfReservation(long reservationId) {
        Long id = jdbcTemplate.queryForObject("""
                SELECT COALESCE(r.payment_id, p.id) FROM reservations r LEFT JOIN payments p ON p.reservation_id = r.id
                WHERE r.id = ?""", Long.class, reservationId);
        if (id == null) {
            throw new IllegalStateException("예매의 결제가 없다: " + reservationId);
        }
        return id;
    }

    /** 예매 행의 나눠 선물 열(payment_id, split_from_reservation_id, cancel_declines, V14). */
    public Map<String, Object> reservationSplit(long reservationId) {
        return jdbcTemplate.queryForMap("SELECT payment_id, split_from_reservation_id, cancel_declines FROM reservations WHERE id = ?", reservationId);
    }

    /** 결제의 예매 id(오름차순, 취소한 예매 포함). 예매의 결제가 비어 있으면 결제의 reservation_id로 센다. */
    public List<Long> reservationIdsOfPayment(long paymentId) {
        return jdbcTemplate.queryForList("""
                SELECT r.id FROM reservations r LEFT JOIN payments p ON p.reservation_id = r.id
                WHERE COALESCE(r.payment_id, p.id) = ? ORDER BY r.id""", Long.class, paymentId);
    }

    /** 결제 행의 토스 결제 취소 거절 횟수(결정 0582)와 일부 취소 가능 여부(V14). */
    public Map<String, Object> paymentCancelState(long paymentId) {
        return jdbcTemplate.queryForMap("SELECT status, cancel_declines, partial_cancelable FROM payments WHERE id = ?", paymentId);
    }

    /** 예매의 결제(payment_id)를 SQL로 비운다. 직전 판 백엔드(V14를 모름)가 만든 예매를 흉내 낸다(되돌리기 호환). */
    public void clearReservationPayment(long reservationId) {
        jdbcTemplate.update("UPDATE reservations SET payment_id = NULL WHERE id = ?", reservationId);
    }

    /** 결제의 일부 취소 가능 여부를 SQL로 바꾼다(예전 결제·값을 저장하기 전의 결제 흉내, null이면 비움). */
    public void updatePartialCancelable(long paymentId, @Nullable Boolean partialCancelable) {
        jdbcTemplate.update("UPDATE payments SET partial_cancelable = ? WHERE id = ?", partialCancelable, paymentId);
    }

    /** 예매의 결제를 한 사용자(결제는 선물해도 바뀌지 않는다, R10). */
    public long paymentUserOfReservation(long reservationId) {
        Long user = jdbcTemplate.queryForObject("SELECT user_id FROM payments WHERE id = ?", Long.class, paymentIdOfReservation(reservationId));
        if (user == null) {
            throw new IllegalStateException("예매의 결제가 없다: " + reservationId);
        }
        return user;
    }

    /** 예매의 상태(CONFIRMED·CANCELED, 응답에 나오지 않는 내부 상태). */
    public String reservationStatus(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, reservationId);
    }

    /** 예매의 취소 시각. 취소하지 않았으면 null. */
    public @Nullable Timestamp reservationCanceledAt(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT canceled_at FROM reservations WHERE id = ?", Timestamp.class, reservationId);
    }

    /** 예매의 예매번호. */
    public String reservationNumber(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT reservation_number FROM reservations WHERE id = ?", String.class, reservationId);
    }

    /** 모든 예매의 예매번호(예매 id 오름차순). */
    public List<String> reservationNumbers() {
        return jdbcTemplate.queryForList("SELECT reservation_number FROM reservations ORDER BY id", String.class);
    }

    /** 예매의 결제 상태(SUCCEEDED·REFUNDED). 예매 하나에 결제는 하나다(나뉜 예매들은 같은 결제, {@link #paymentIdOfReservation}). */
    public String paymentStatusOfReservation(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT status FROM payments WHERE id = ?", String.class, paymentIdOfReservation(reservationId));
    }

    /** 예매의 결제 행(id와 {@link #payment}의 열). 예매 하나에 결제는 하나다. */
    public Map<String, Object> paymentRowOfReservation(long reservationId) {
        long id = paymentIdOfReservation(reservationId);
        Map<String, Object> row = new LinkedHashMap<>(payment(id));
        row.put("id", id);
        return row;
    }

    /** 모든 결제 행의 수. */
    public int countPayments() {
        return count("SELECT count(*) FROM payments");
    }

    /** 선점의 결제 상태(READY·SUCCEEDED·FAILED·CLOSED·REFUNDED)를 결제 id 순서로. */
    public List<String> paymentStatusesOf(long holdId) {
        return jdbcTemplate.queryForList("SELECT status FROM payments WHERE hold_id = ? ORDER BY id", String.class, holdId);
    }

    /** 선점의 결제 id(오름차순). */
    public List<Long> paymentIdsOf(long holdId) {
        return jdbcTemplate.queryForList("SELECT id FROM payments WHERE hold_id = ? ORDER BY id", Long.class, holdId);
    }

    /**
     * 결제 행 하나(user_id, hold_id, order_id, amount, status, reservation_id, payment_key, approved_at, confirm_payment_key, confirm_amount,
     * response_status, response_body).
     */
    public Map<String, Object> payment(long paymentId) {
        return jdbcTemplate.queryForMap("""
                SELECT user_id, hold_id, order_id, amount, status, reservation_id, payment_key, approved_at,
                       confirm_payment_key, confirm_amount, response_status, response_body
                FROM payments WHERE id = ?""", paymentId);
    }

    /** 주문 번호의 결제 행(위와 같은 열). */
    public Map<String, Object> paymentOfOrder(String orderId) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM payments WHERE order_id = ?", Long.class, orderId);
        if (id == null) {
            throw new IllegalStateException("주문이 없다: " + orderId);
        }
        return payment(id);
    }

    /** 주문 번호의 결제 행(id와 {@link #payment}의 열). */
    public Map<String, Object> paymentRowOfOrder(String orderId) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM payments WHERE order_id = ?", Long.class, orderId);
        if (id == null) {
            throw new IllegalStateException("주문이 없다: " + orderId);
        }
        Map<String, Object> row = new LinkedHashMap<>(payment(id));
        row.put("id", id);
        return row;
    }

    /** 주문 번호의 결제 상태(READY·SUCCEEDED·FAILED·CLOSED·REFUNDED). */
    public String orderStatus(String orderId) {
        return jdbcTemplate.queryForObject("SELECT status FROM payments WHERE order_id = ?", String.class, orderId);
    }

    /** 주문 번호의 결제 행을 만든 시각. */
    public Timestamp paymentCreatedAt(String orderId) {
        return jdbcTemplate.queryForObject("SELECT created_at FROM payments WHERE order_id = ?", Timestamp.class, orderId);
    }

    /** 결제 행의 상태를 SQL로 직접 바꾼다(주문 정리가 닫은 주문 흉내 등). */
    public void updatePaymentStatus(String orderId, String status) {
        jdbcTemplate.update("UPDATE payments SET status = ? WHERE order_id = ?", status, orderId);
    }

    /** 선점의 만료 시각(저장 값). */
    public @Nullable Timestamp holdExpiresAt(long holdId) {
        return jdbcTemplate.queryForObject("SELECT expires_at FROM holds WHERE id = ?", Timestamp.class, holdId);
    }

    /**
     * 취소하지 않은(CONFIRMED) 예매 행을 SQL로 직접 만들고 id를 돌려준다(스키마 제약 테스트용). 예매번호는 겹치지 않게 정해 준다.
     * 좌석은 {@link #insertReservationSeat}로 따로 넣는다.
     */
    public long insertReservation(long userId, long performanceId, long holdId, long amount, Instant reservedAt) {
        String digits = String.format("%08d", reservationNumberSequence.incrementAndGet());
        String number = "2026-0101-" + digits.substring(0, 4) + "-" + digits.substring(4);
        return insertReservation(userId, performanceId, holdId, amount, reservedAt, number);
    }

    /** 예매번호를 정해 취소하지 않은(CONFIRMED) 예매 행을 SQL로 직접 만들고 id를 돌려준다(스키마 제약 테스트용). */
    public long insertReservation(long userId, long performanceId, long holdId, long amount, Instant reservedAt, String reservationNumber) {
        return insert("""
                INSERT INTO reservations (user_id, performance_id, hold_id, amount, reserved_at, status, reservation_number)
                VALUES (?, ?, ?, ?, ?, 'CONFIRMED', ?) RETURNING id""",
                userId, performanceId, holdId, amount, Timestamp.from(reservedAt), reservationNumber);
    }

    /** 예매 행의 상태·취소 시각을 SQL로 직접 바꾼다(스키마 제약 테스트용). */
    public void updateReservationStatus(long reservationId, String status, @Nullable Instant canceledAt) {
        jdbcTemplate.update("UPDATE reservations SET status = ?, canceled_at = ? WHERE id = ?",
                status, canceledAt == null ? null : Timestamp.from(canceledAt), reservationId);
    }

    /** 예매에 좌석 하나를 SQL로 직접 넣는다(스키마 제약 테스트용). */
    public void insertReservationSeat(long reservationId, long seatId) {
        jdbcTemplate.update("INSERT INTO reservation_seats (reservation_id, seat_id) VALUES (?, ?)", reservationId, seatId);
    }

    /** 결제 행을 SQL로 직접 만들고 id를 돌려준다(스키마 제약 테스트용). */
    public long insertPayment(long userId, long holdId, long amount, String status, @Nullable Long reservationId, Instant createdAt) {
        return insert("""
                INSERT INTO payments (user_id, hold_id, amount, status, reservation_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", userId, holdId, amount, status, reservationId, Timestamp.from(createdAt));
    }

    private long insert(String sql, Object... args) {
        Long id = jdbcTemplate.queryForObject(sql, Long.class, args);
        if (id == null) {
            throw new IllegalStateException("id를 돌려받지 못했다: " + sql);
        }
        return id;
    }

    private int count(String sql, Object... args) {
        Integer count = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return count == null ? 0 : count;
    }
}
