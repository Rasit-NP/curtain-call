package com.curtaincall.reservation;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.confirm;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.cancelSeats;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import com.curtaincall.payment.infra.FakeTossPayments;
import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.DatabaseLocks.Observed;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 나눠 선물과 나뉜 예매의 취소에 동시에 오는 요청(Issue #166, R9·R10·R2, spec 2.4, 결정 0663). 취소는 결제 행 → 예매 행 → 좌석, 선물은 받는 사람의 사용자 행 → 예매 행을 잠근다.
 * 같은 결제에서 나온 예매들의 취소는 결제 행에서, 같은 예매의 나누기·선물·취소는 예매 행에서, 받는 사람의 선점과 선물은 받는 사람의 사용자 행에서 한 줄로 선다.
 *
 * <p>요청은 {@code CountDownLatch}로 함께 출발시켜 반복하고, 앞 요청을 멈춰야 하는 경우만 가짜 토스의 결제 취소 멈추기(래치)를 쓴다.
 * 멈춘 동안 보낸 요청이 DB 행 잠금을 기다리는지(또는 기다리지 않고 끝나는지)를 PostgreSQL에서 확인한 뒤({@link DatabaseLocks}) 풀어 준다(결정 0143). 응답과 DB 최종 상태를 함께 검증한다.
 */
class ReservationSplitGiftConcurrencyTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. 시계의 기본 시각(2026-12-01T10:00:00Z)보다 한참 뒤라 반복 중에 시작하거나 마감이 오지 않는다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final int PRICE = 30000;
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final int REPETITIONS = 20;
    private static final int SAME_REQUESTS = 5;
    private static final int SAME_REPETITIONS = 5;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private DatabaseLocks locks;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ExecutorService executor;
    private long venue;
    private int performanceCount;
    private long alice;
    private long bada;
    private long carol;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(SAME_REQUESTS + 1);
        venue = performances.createVenue("나눠선물동시홀");
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        carol = testUsers.create("carol", "carol-password", "캐롤");
    }

    @AfterEach
    void tearDown() {
        // 실패한 테스트가 멈춘 환불을 남기지 않게 푼다.
        toss.reset();
        executor.shutdownNow();
    }

    /**
     * 같은 결제에서 나온 두 예매(A의 A1·A2, 바다의 A3·A4)의 취소가 동시에 오면 둘 다 그 예매의 금액만 환불하고, 마지막 취소가 결제를 REFUNDED로 바꾼다.
     * 결제 행 잠금이 없으면 두 취소가 서로의 커밋을 보지 못해 둘 다 '다른 예매가 남음'으로 끝나 결제가 SUCCEEDED로 남을 수 있다.
     */
    @Test
    @DisplayName("R9: 같은 결제에서 나뉜 두 예매를 각자 동시에 취소하면 둘 다 204이고 토스 일부 취소가 두 번(60,000원씩), 토스의 남은 금액은 0, 결제는 REFUNDED다(20회 반복)")
    void concurrentCancelsOfSplitReservationsOfOnePayment() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 4);
            long original = reserve(alice, performance, seats);
            assertThat(status(submit(giftSeats(alice, original, "바다", seats[2], seats[3])))).isEqualTo(204);
            long split = latestReservationOf(bada);
            String paymentKey = paymentKeyOf(original);
            toss.clearCalls();

            List<Future<MvcResult>> results = submitTogether(List.of(cancel(alice, original), cancel(bada, split)));

            String what = "반복 " + round;
            assertThat(status(results.get(0))).as(what + " A의 취소").isEqualTo(204);
            assertThat(status(results.get(1))).as(what + " 바다의 취소").isEqualTo(204);
            assertThat(toss.cancels().processedCount()).as(what).isEqualTo(2);
            assertThat(toss.cancels().requests()).extracting(r -> r.cancelAmount()).as(what).containsOnly(2L * PRICE);
            assertThat(toss.balance(paymentKey)).as(what + " 토스의 남은 금액").isZero();
            assertThat(payments.paymentStatusOfReservation(original)).as(what).isEqualTo("REFUNDED");
            for (long seat : seats) {
                assertThat(holds.seatStatus(seat)).as(what).isEqualTo("AVAILABLE");
            }
        }
    }

    /** 한 결제의 취소가 토스 결제 취소에서 멈춘 동안(결제 행을 쥔 채) 같은 결제의 다른 예매 취소는 결제 행을 기다린다. */
    @Test
    @DisplayName("R9: 나뉜 예매의 취소가 토스 일부 취소를 기다리는 동안 같은 결제의 다른 예매 취소는 결제 행을 기다렸다가 처리된다(토스 결제 취소를 래치로 멈춤)")
    void cancelOfSamePaymentWaitsOnPaymentRow() throws Exception {
        long performance = newPerformance();
        long[] seats = addSeats(performance, 4);
        long original = reserve(alice, performance, seats);
        assertThat(status(submit(giftSeats(alice, original, "바다", seats[2], seats[3])))).isEqualTo(204);
        long split = latestReservationOf(bada);
        toss.clearCalls();

        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> first = submit(cancel(bada, split));
        assertThat(pause.awaitEntered(WAIT)).as("바다의 취소가 토스 일부 취소에서 멈춤").isTrue();
        Future<MvcResult> second = submit(cancel(alice, original));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, second);
        pause.resume();

        assertThat(observed).as("A의 취소는 바다의 취소가 쥔 결제 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(status(first)).isEqualTo(204);
        assertThat(status(second)).isEqualTo(204);
        assertThat(toss.cancels().requests()).extracting(r -> r.idempotencyKey()).containsExactly(
                "cancel-" + payments.paymentIdOfReservation(original) + "-r" + split, "cancel-" + payments.paymentIdOfReservation(original));
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("REFUNDED");
    }

    /**
     * 앞 예매(바다)의 일부 취소가 토스에서 멈췄다가 거절되는 동안 같은 결제의 다른 예매(A) 취소는 결제 행을 기다렸다가 보통처럼 처리된다.
     * 바다의 예매가 남았으므로 결제는 SUCCEEDED이고, 바다가 다시 취소해 승인되면(새 토스 멱등 키) 그때 REFUNDED다.
     */
    @Test
    @DisplayName("R9: 앞 예매의 일부 취소가 거절되면 같은 결제의 다른 예매 취소는 보통처럼 204이고 결제는 SUCCEEDED로 남으며, 거절된 예매를 다시 취소해 승인될 때 결제가 REFUNDED다")
    void declinedCancelDoesNotRefundPaymentOfOtherReservation() throws Exception {
        long performance = newPerformance();
        long[] seats = addSeats(performance, 4);
        long original = reserve(alice, performance, seats);
        assertThat(status(submit(giftSeats(alice, original, "바다", seats[2], seats[3])))).isEqualTo(204);
        long split = latestReservationOf(bada);
        long paymentId = payments.paymentIdOfReservation(original);
        String paymentKey = paymentKeyOf(original);
        toss.clearCalls();

        toss.cancels().declineNext();
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> declined = submit(cancel(bada, split));
        assertThat(pause.awaitEntered(WAIT)).as("바다의 취소가 토스 일부 취소에서 멈춤").isTrue();
        Future<MvcResult> other = submit(cancel(alice, original));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, other);
        pause.resume();

        assertThat(observed).as("A의 취소는 결제 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(status(declined)).isEqualTo(402);
        assertThat(code(declined)).isEqualTo("REFUND_FAILED");
        assertThat(status(other)).isEqualTo(204);
        assertThat(payments.reservationStatus(split)).isEqualTo("CONFIRMED");
        assertThat(payments.reservationStatus(original)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(original)).as("바다의 예매가 남음").isEqualTo("SUCCEEDED");
        assertThat(toss.balance(paymentKey)).isEqualTo(2L * PRICE);
        assertThat(holds.seatStatus(seats[2])).isEqualTo("SOLD");

        assertThat(status(submit(cancel(bada, split)))).isEqualTo(204);
        assertThat(toss.cancels().requests()).extracting(r -> r.idempotencyKey()).containsExactly(
                "cancel-" + paymentId + "-r" + split, "cancel-" + paymentId, "cancel-" + paymentId + "-r" + split + "-2");
        assertThat(toss.balance(paymentKey)).isZero();
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("REFUNDED");
    }

    /**
     * 같은 예매의 나눠 선물과 취소(확인 창의 좌석 A1~A4)가 동시에 오면 하나만 처리된다. 나누기가 먼저면 취소는 좌석이 바뀌어 409이고 토스를 부르지 않으며,
     * 취소가 먼저면 선물은 취소한 예매라 404다. 예매 행 잠금이 없으면 취소가 나뉘기 전의 금액(120,000원)을 환불하거나 나누기가 취소한 예매를 나눈다.
     */
    @Test
    @DisplayName("R9·R10: 같은 예매에 나눠 선물과 확인 창의 좌석을 담은 취소가 동시에 오면 하나만 처리된다(나누기가 먼저면 취소는 409 RESERVATION_CHANGED, 취소가 먼저면 선물은 404. 20회 반복)")
    void splitGiftAndCancelOfTheSameReservation() throws Exception {
        int splitsFirst = 0;
        int cancelsFirst = 0;
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 4);
            long original = reserve(alice, performance, seats);
            toss.clearCalls();

            List<Future<MvcResult>> results = submitTogether(List.of(
                    giftSeats(alice, original, "바다", seats[2], seats[3]), cancelSeats(alice, original, seats)));
            int gift = status(results.get(0));
            int cancel = status(results.get(1));

            String what = "반복 " + round + "(선물 " + gift + ", 취소 " + cancel + ")";
            if (gift == 204) {
                splitsFirst++;
                assertThat(cancel).as(what).isEqualTo(409);
                assertThat(code(results.get(1))).as(what).isEqualTo("RESERVATION_CHANGED");
                assertThat(toss.cancels().callCount()).as(what).isZero();
                assertThat(payments.reservationStatus(original)).as(what).isEqualTo("CONFIRMED");
                assertThat(payments.reservationSeatIds(original)).as(what).containsExactly(seats[0], seats[1]);
                assertThat(payments.reservationIdsOfPayment(payments.paymentIdOfReservation(original))).as(what).hasSize(2);
            } else {
                cancelsFirst++;
                assertThat(cancel).as(what).isEqualTo(204);
                assertThat(gift).as(what).isEqualTo(404);
                assertThat(code(results.get(0))).as(what).isEqualTo("NOT_FOUND");
                assertThat(toss.cancels().requests()).extracting(r -> r.cancelAmount()).as(what + " 전액 취소").containsExactly((Long) null);
                assertThat(payments.reservationIdsOfPayment(payments.paymentIdOfReservation(original))).as(what).containsExactly(original);
            }
        }
        System.out.println("나누기가 먼저 " + splitsFirst + "회, 취소가 먼저 " + cancelsFirst + "회");
    }

    /** 같은 좌석의 나눠 선물끼리는 예매 행에서 한 줄로 선다. 받는 사람이 다르면 나중 요청은 나간 좌석이라 409, 같으면 이미 선물함(204)이고 한 번만 나뉜다. */
    @Test
    @DisplayName("R10: 같은 좌석(A3·A4)을 서로 다른 받는 사람 다섯에게 동시에 나눠 선물하면 하나만 204이고 나머지는 409 RESERVATION_CHANGED이며, "
            + "같은 받는 사람에게 다섯 번 보내면 모두 204이고 한 번만 나뉜다(5회 반복)")
    void concurrentSplitsOfTheSameSeats() throws Exception {
        List<Long> recipients = IntStream.range(0, SAME_REQUESTS)
                .mapToObj(i -> testUsers.create("recipient" + i, "recipient-password", "받는이" + i)).toList();
        for (int round = 0; round < SAME_REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 4);

            long toFive = reserve(alice, performance, seats);
            List<Future<MvcResult>> different = submitTogether(IntStream.range(0, SAME_REQUESTS)
                    .mapToObj(i -> giftSeats(alice, toFive, "받는이" + i, seats[2], seats[3])).toList());
            int winners = 0;
            for (int i = 0; i < SAME_REQUESTS; i++) {
                if (status(different.get(i)) == 204) {
                    winners++;
                    assertThat(latestReservationOf(recipients.get(i))).isNotNull();
                } else {
                    assertThat(status(different.get(i))).as("반복 " + round + " 받는이" + i).isEqualTo(409);
                    assertThat(code(different.get(i))).isEqualTo("RESERVATION_CHANGED");
                }
            }
            assertThat(winners).as("반복 " + round + " 204의 수").isEqualTo(1);
            assertThat(payments.reservationIdsOfPayment(payments.paymentIdOfReservation(toFive))).hasSize(2);
            assertThat(payments.reservationSeatIds(toFive)).containsExactly(seats[0], seats[1]);
            assertThat(payments.reservation(toFive).get("amount")).isEqualTo(2L * PRICE);

            // 같은 받는 사람에게 다섯 번: 앞 공연의 예매를 모두 취소하고 새로 만든다(4석 한도).
            assertThat(status(submit(cancel(alice, toFive)))).isEqualTo(204);
            long toOne = reserve(alice, performance, seats[0], seats[1]);
            List<Future<MvcResult>> same = submitTogether(IntStream.range(0, SAME_REQUESTS)
                    .mapToObj(i -> giftSeats(alice, toOne, "바다", seats[1])).toList());
            for (Future<MvcResult> result : same) {
                assertThat(status(result)).as("반복 " + round + " 같은 받는 사람").isEqualTo(204);
            }
            assertThat(payments.reservationIdsOfPayment(payments.paymentIdOfReservation(toOne))).as("반복 " + round).hasSize(2);
            assertThat(payments.reservationSeatIds(toOne)).containsExactly(seats[0]);
        }
    }

    @Test
    @DisplayName("R10: 같은 예매의 서로 다른 좌석(A3은 바다, A4는 캐롤)을 동시에 나눠 선물하면 둘 다 204이고, 원래 예매는 A1·A2(60,000원)로 남으며 금액 합은 결제 금액이다(5회 반복)")
    void concurrentSplitsOfDifferentSeats() throws Exception {
        for (int round = 0; round < SAME_REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 4);
            long original = reserve(alice, performance, seats);

            List<Future<MvcResult>> results = submitTogether(List.of(
                    giftSeats(alice, original, "바다", seats[2]), giftSeats(alice, original, "캐롤", seats[3])));

            String what = "반복 " + round;
            assertThat(status(results.get(0))).as(what).isEqualTo(204);
            assertThat(status(results.get(1))).as(what).isEqualTo(204);
            assertThat(payments.reservationSeatIds(original)).as(what).containsExactly(seats[0], seats[1]);
            assertThat(payments.reservation(original).get("amount")).as(what).isEqualTo(2L * PRICE);
            List<Long> all = payments.reservationIdsOfPayment(payments.paymentIdOfReservation(original));
            assertThat(all).as(what).hasSize(3);
            assertThat(all.stream().mapToLong(id -> (long) payments.reservation(id).get("amount")).sum()).as(what).isEqualTo(4L * PRICE);
        }
    }

    /** 나눠 선물은 결제 행을 잠그지 않는다(결정 0663의 3번). 같은 결제의 다른 예매 취소가 토스를 기다리는 동안에도 기다리지 않고 끝난다. */
    @Test
    @DisplayName("R10: 같은 결제에서 나뉜 다른 예매의 취소가 토스 일부 취소를 기다리는 동안에도 남은 예매의 나눠 선물은 기다리지 않고 204다(토스 결제 취소를 래치로 멈춤)")
    void splitDoesNotWaitForOtherReservationCancel() throws Exception {
        long performance = newPerformance();
        long[] seats = addSeats(performance, 4);
        long original = reserve(alice, performance, seats);
        assertThat(status(submit(giftSeats(alice, original, "바다", seats[3])))).isEqualTo(204);
        long split = latestReservationOf(bada);

        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> canceling = submit(cancel(bada, split));
        assertThat(pause.awaitEntered(WAIT)).isTrue();
        Future<MvcResult> splitting = submit(giftSeats(alice, original, "캐롤", seats[2]));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, splitting);
        assertThat(observed).as("나눠 선물은 결제 행을 기다리지 않는다").isEqualTo(Observed.FINISHED);
        assertThat(status(splitting)).isEqualTo(204);
        pause.resume();

        assertThat(status(canceling)).isEqualTo(204);
        assertThat(payments.reservationSeatIds(original)).containsExactly(seats[0], seats[1]);
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("SUCCEEDED");
    }

    @Test
    @DisplayName("R2·R10: 받는 사람의 3석 선점과 그 사람에게 오는 2석 나눠 선물이 동시에 오면 하나만 성공하고 나머지는 409 HOLD_LIMIT_EXCEEDED이며 받는 사람은 4석을 넘지 않는다(20회 반복)")
    void recipientHoldAndSplitGiftNeverExceedFourSeats() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 7);
            long original = reserve(alice, performance, seats[0], seats[1], seats[2], seats[3]);

            List<Future<MvcResult>> results = submitTogether(List.of(
                    hold(bada, performance, seats[4], seats[5], seats[6]), giftSeats(alice, original, "바다", seats[2], seats[3])));
            int held = status(results.get(0));
            int gifted = status(results.get(1));

            String what = "반복 " + round + "(선점 " + held + ", 선물 " + gifted + ")";
            if (held == 201) {
                assertThat(gifted).as(what).isEqualTo(409);
                assertThat(code(results.get(1))).as(what).isEqualTo("HOLD_LIMIT_EXCEEDED");
                assertThat(payments.reservationSeatIds(original)).as(what).hasSize(4);
            } else {
                assertThat(held).as(what).isEqualTo(409);
                assertThat(code(results.get(0))).as(what).isEqualTo("HOLD_LIMIT_EXCEEDED");
                assertThat(gifted).as(what).isEqualTo(204);
            }
            assertThat(ownedSeats(bada, performance)).as(what + " 받는 사람의 보유 좌석 수").isLessThanOrEqualTo(4);
        }
    }

    /** DB에서 센 사용자의 보유 좌석 수(R2): 그 공연의 유효한 선점의 좌석 + 지금 가진 취소하지 않은 예매의 좌석. */
    private int ownedSeats(long userId, long performanceId) {
        Integer held = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM hold_seats hs JOIN holds h ON h.id = hs.hold_id
                WHERE h.user_id = ? AND h.performance_id = ? AND h.status = 'ACTIVE' AND h.expires_at > ?""",
                Integer.class, userId, performanceId, Timestamp.from(clock.instant()));
        Integer reserved = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM reservation_seats rs JOIN reservations r ON r.id = rs.reservation_id
                WHERE r.user_id = ? AND r.performance_id = ? AND r.status = 'CONFIRMED'""", Integer.class, userId, performanceId);
        return (held == null ? 0 : held) + (reserved == null ? 0 : reserved);
    }

    /** 사용자가 지금 가진 가장 나중 예매(id가 가장 큼). */
    private long latestReservationOf(long userId) {
        Long id = jdbcTemplate.queryForObject("SELECT max(id) FROM reservations WHERE user_id = ?", Long.class, userId);
        assertThat(id).as("사용자 " + userId + "의 예매").isNotNull();
        return id;
    }

    private String paymentKeyOf(long reservation) {
        return (String) payments.paymentRowOfReservation(reservation).get("payment_key");
    }

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long performanceId, long... seatIds) throws Exception {
        MvcResult held = mockMvc.perform(hold(userId, performanceId, seatIds)).andReturn();
        assertThat(held.getResponse().getStatus()).as("준비 선점").isEqualTo(201);
        MvcResult paid = mockMvc.perform(confirm(prepareOrder(userId, holdId(held)))).andReturn();
        assertThat(paid.getResponse().getStatus()).as("준비 결제").isEqualTo(201);
        return reservationId(paid);
    }

    /** 같은 공연장에 같은 시작 시각의 공연은 하나뿐이므로(V6) 공연마다 시작 시각을 1초씩 다르게 둔다. */
    private long newPerformance() {
        int n = performanceCount++;
        return performances.createPerformance("나눠 선물 동시 공연 " + n, venue, STARTS_AT.plusSeconds(n), PRICE);
    }

    private long[] addSeats(long performance, int count) {
        return IntStream.rangeClosed(1, count).mapToLong(i -> performances.addSeat(performance, "A", i, 1, i)).toArray();
    }

    private Future<MvcResult> submit(RequestBuilder request) {
        return executor.submit(() -> mockMvc.perform(request).andReturn());
    }

    /** 요청을 스레드 하나씩에 맡겨 동시에 출발시킨다. 요청 빌더는 요청마다 따로 만든 것을 넘긴다. */
    private List<Future<MvcResult>> submitTogether(List<? extends RequestBuilder> requests) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (RequestBuilder request : requests) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(request).andReturn();
            }));
        }
        assertThat(ready.await(WAIT.toSeconds(), TimeUnit.SECONDS)).as("모든 요청 스레드가 준비됨").isTrue();
        start.countDown();
        return futures;
    }

    private static int status(Future<MvcResult> future) throws Exception {
        return future.get(WAIT.toSeconds(), TimeUnit.SECONDS).getResponse().getStatus();
    }

    private static String code(Future<MvcResult> future) throws Exception {
        return HoldRequests.code(future.get(WAIT.toSeconds(), TimeUnit.SECONDS));
    }
}
