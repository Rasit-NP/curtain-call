package com.curtaincall.reservation;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.pay;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.gift;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import com.curtaincall.payment.infra.FakePaymentGateway;
import com.curtaincall.payment.infra.FakeRefundGateway;
import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.DatabaseLocks.Observed;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 예매 선물과 동시에 오는 요청(R10, R2, spec 2.4, 결정 0401). 선물은 받는 사람의 사용자 행 → 예매 행을 잠그고, 현재 시각은 모두 잠근 뒤 읽는다.
 * 같은 예매의 선물·취소·선물은 예매 행에서, 받는 사람의 선점·결제와 같은 사람에게 오는 선물은 받는 사람의 사용자 행에서 한 줄로 선다.
 *
 * <p>선물에는 외부 호출이 없어 선물 자체를 멈출 수 없다. 그래서 같은 예매의 선물·취소와 받는 사람의 선점·다른 선물은 {@code CountDownLatch}로 함께 출발시켜 20번 반복하고,
 * 앞 요청을 멈춰야 하는 경우만 모의 환불·모의 결제의 멈추기(래치)를 쓴다. 멈춘 동안 보낸 선물이 DB 행 잠금을 기다리기 시작한 것을 PostgreSQL에서 확인한 뒤
 * ({@link DatabaseLocks}) 풀어 준다(결정 0143). 응답과 DB 최종 상태를 함께 검증한다.
 */
class ReservationGiftConcurrencyTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. 시계의 기본 시각(2026-12-01T10:00:00Z)보다 한참 뒤라 반복 중에 시작하거나 마감이 오지 않는다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R3: 선점은 5분간 유효하다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration VALIDITY = Duration.ofMinutes(5);
    private static final int PRICE = 30000;
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final int REPETITIONS = 20;
    private static final int SAME_RESERVATION_GIFTS = 5;
    private static final int SAME_RESERVATION_REPETITIONS = 5;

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
    private long bob;
    private long carol;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(SAME_RESERVATION_GIFTS + 1);
        venue = performances.createVenue("선물동시홀");
        alice = testUsers.create("alice", "alice-password", "Alice");
        bob = testUsers.create("bob", "bob-password", "Bob");
        carol = testUsers.create("carol", "carol-password", "캐롤");
    }

    @AfterEach
    void tearDown() {
        // 실패한 테스트가 멈춘 결제·환불을 남기지 않게 푼다.
        paymentGateway.reset();
        refundGateway.reset();
        executor.shutdownNow();
    }

    /**
     * 선물이 먼저 커밋되면 보낸 사람의 취소는 다른 사용자의 예매를 읽어 404이고 모의 환불을 부르지 않는다. 취소가 먼저 승인되면 선물은 취소한 예매를 읽어 404다.
     * 어느 쪽이 먼저든 한 예매에 선물과 취소가 둘 다 처리되지 않는다. 예매 행 잠금이 없으면 선물이 취소한 예매를 옮기거나(되살리거나) 취소가 받은 예매를 환불한다.
     */
    @Test
    @DisplayName("R10: 같은 예매에 선물과 보낸 사람의 취소가 동시에 오면 하나만 처리된다(선물이 먼저면 취소는 404이고 모의 환불을 부르지 않으며, 취소가 먼저면 선물은 404. 20회 반복)")
    void giftAndCancelOfTheSameReservation() throws Exception {
        int giftsFirst = 0;
        int cancelsFirst = 0;
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 2);
            long reservation = reserve(alice, performance, seats);
            refundGateway.reset();

            List<Future<MvcResult>> results = submitTogether(List.of(gift(alice, reservation, "Bob"), cancel(alice, reservation)));
            int gift = status(results.get(0));
            int cancel = status(results.get(1));

            String what = "반복 " + round + "(선물 " + gift + ", 취소 " + cancel + ")";
            if (gift == 204) {
                giftsFirst++;
                assertThat(cancel).as(what).isEqualTo(404);
                assertThat(code(results.get(1))).as(what).isEqualTo("NOT_FOUND");
                assertThat(refundGateway.callCount()).as(what + " 모의 환불").isZero();
                assertThat(payments.reservationOwner(reservation)).as(what).isEqualTo(bob);
                assertThat(payments.reservationStatus(reservation)).as(what).isEqualTo("CONFIRMED");
                assertThat(payments.paymentStatusOfReservation(reservation)).as(what).isEqualTo("SUCCEEDED");
                assertThat(holds.seatStatus(seats[0])).as(what).isEqualTo("SOLD");
            } else {
                cancelsFirst++;
                assertThat(gift).as(what).isEqualTo(404);
                assertThat(code(results.get(0))).as(what).isEqualTo("NOT_FOUND");
                assertThat(cancel).as(what).isEqualTo(204);
                assertThat(refundGateway.callCount()).as(what + " 모의 환불").isEqualTo(1);
                assertThat(payments.reservationOwner(reservation)).as(what).isEqualTo(alice);
                assertThat(payments.reservationGiftedBy(reservation)).as(what).isNull();
                assertThat(payments.reservationStatus(reservation)).as(what).isEqualTo("CANCELED");
                assertThat(payments.paymentStatusOfReservation(reservation)).as(what).isEqualTo("REFUNDED");
                assertThat(holds.seatStatus(seats[0])).as(what).isEqualTo("AVAILABLE");
            }
        }
        assertThat(giftsFirst + cancelsFirst).isEqualTo(REPETITIONS);
    }

    /**
     * 취소가 모의 환불에서 멈춘 동안(예매 행과 좌석을 쥔 채) 같은 예매를 선물한다. 선물은 예매 행을 기다렸다가, 환불이 승인됐으면 CANCELED를 읽어 404이고,
     * 거절돼 되돌려졌으면 그대로인 예매를 옮겨 204다. 예매 행 잠금이 없으면 선물은 커밋 전의 예매(CONFIRMED)를 읽고 옮기려 한다.
     */
    @ParameterizedTest(name = "환불 승인 {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("R10: 취소가 모의 환불을 기다리는 동안 같은 예매의 선물은 기다렸다가, 환불이 승인되면 404, 거절되면 204로 옮겨진다(모의 환불을 래치로 멈춤)")
    void giftWaitsForCancelInProgress(boolean refundApproved) throws Exception {
        long performance = newPerformance();
        long[] seats = addSeats(performance, 2);
        long reservation = reserve(alice, performance, seats);

        if (!refundApproved) {
            refundGateway.declineNext();
        }
        FakeRefundGateway.Pause pause = refundGateway.pauseNext();
        Future<MvcResult> canceling = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("취소가 판정을 통과해 모의 환불에서 멈춤").isTrue();
        Future<MvcResult> gifting = submit(gift(alice, reservation, "Bob"));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, gifting);
        pause.resume();

        if (refundApproved) {
            assertThat(status(canceling)).as("취소").isEqualTo(204);
            assertThat(status(gifting)).as("선물(" + observed + ")").isEqualTo(404);
            assertThat(code(gifting)).isEqualTo("NOT_FOUND");
            assertThat(payments.reservationOwner(reservation)).isEqualTo(alice);
            assertThat(payments.reservationGiftedBy(reservation)).isNull();
            assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
            assertThat(holds.seatStatus(seats[0])).isEqualTo("AVAILABLE");
        } else {
            assertThat(status(canceling)).as("취소").isEqualTo(402);
            assertThat(status(gifting)).as("선물(" + observed + ")").isEqualTo(204);
            assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
            assertThat(payments.reservationGiftedBy(reservation)).isEqualTo(alice);
            assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
            assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("SUCCEEDED");
            assertThat(holds.seatStatus(seats[0])).isEqualTo("SOLD");
        }
        assertThat(observed).as("선물은 취소가 쥔 예매 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(refundGateway.callCount()).isEqualTo(1);
    }

    /** 같은 예매의 선물끼리도 예매 행에서 한 줄로 선다. 먼저 옮긴 뒤 나중 선물은 받는 사람이 같으면 이미 선물함(204), 다르면 다른 사용자의 예매(404)다. */
    @Test
    @DisplayName("R10: 같은 예매를 서로 다른 받는 사람 다섯에게 동시에 선물하면 하나만 204이고 나머지는 404이며, 같은 받는 사람에게 다섯 번 보내면 모두 204이고 예매는 한 번만 옮겨진다(5회 반복)")
    void concurrentGiftsOfTheSameReservationMoveItOnce() throws Exception {
        List<Long> recipients = IntStream.range(0, SAME_RESERVATION_GIFTS)
                .mapToObj(i -> testUsers.create("recipient" + i, "recipient-password", "받는이" + i)).toList();
        for (int round = 0; round < SAME_RESERVATION_REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 2);

            long toFive = reserve(alice, performance, seats[0]);
            List<Future<MvcResult>> different = submitTogether(
                    IntStream.range(0, SAME_RESERVATION_GIFTS).mapToObj(i -> gift(alice, toFive, "받는이" + i)).toList());
            List<Long> winners = new ArrayList<>();
            for (int i = 0; i < SAME_RESERVATION_GIFTS; i++) {
                if (status(different.get(i)) == 204) {
                    winners.add(recipients.get(i));
                } else {
                    assertThat(status(different.get(i))).as("반복 " + round + " 받는이" + i).isEqualTo(404);
                    assertThat(code(different.get(i))).isEqualTo("NOT_FOUND");
                }
            }
            assertThat(winners).as("반복 " + round + " 204를 받은 받는 사람").hasSize(1);
            assertThat(payments.reservationOwner(toFive)).isEqualTo(winners.getFirst());
            assertThat(payments.reservationGiftedBy(toFive)).isEqualTo(alice);

            long toOne = reserve(alice, performance, seats[1]);
            List<Future<MvcResult>> same = submitTogether(
                    IntStream.range(0, SAME_RESERVATION_GIFTS).mapToObj(i -> gift(alice, toOne, "Bob")).toList());
            for (Future<MvcResult> result : same) {
                assertThat(status(result)).as("반복 " + round + " 같은 받는 사람").isEqualTo(204);
            }
            assertThat(payments.reservationOwner(toOne)).isEqualTo(bob);
            assertThat(payments.reservationGiftedBy(toOne)).isEqualTo(alice);
            assertThat(payments.reservationGiftedAt(toOne).toInstant()).isEqualTo(clock.instant());
        }
    }

    /** 받는 사람의 선점과 그 사람에게 오는 선물은 받는 사람의 사용자 행에서 한 줄로 선다. 나중 요청은 앞 요청이 커밋한 보유 좌석 수를 센다. */
    @Test
    @DisplayName("R10: 받는 사람의 3석 선점과 그 사람에게 오는 2석 예매 선물이 동시에 오면 하나만 성공하고 나머지는 409 HOLD_LIMIT_EXCEEDED이며 받는 사람은 4석을 넘지 않는다(20회 반복)")
    void recipientHoldAndGiftNeverExceedFourSeats() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 5);
            long reservation = reserve(alice, performance, seats[0], seats[1]);

            List<Future<MvcResult>> results = submitTogether(List.of(
                    hold(bob, performance, seats[2], seats[3], seats[4]), gift(alice, reservation, "Bob")));
            int held = status(results.get(0));
            int gifted = status(results.get(1));

            String what = "반복 " + round + "(선점 " + held + ", 선물 " + gifted + ")";
            if (held == 201) {
                assertThat(gifted).as(what).isEqualTo(409);
                assertThat(code(results.get(1))).as(what).isEqualTo("HOLD_LIMIT_EXCEEDED");
                assertThat(payments.reservationOwner(reservation)).as(what).isEqualTo(alice);
            } else {
                assertThat(held).as(what).isEqualTo(409);
                assertThat(code(results.get(0))).as(what).isEqualTo("HOLD_LIMIT_EXCEEDED");
                assertThat(gifted).as(what).isEqualTo(204);
                assertThat(payments.reservationOwner(reservation)).as(what).isEqualTo(bob);
            }
            assertThat(ownedSeats(bob, performance)).as(what + " 받는 사람의 보유 좌석 수").isLessThanOrEqualTo(4);
        }
    }

    @Test
    @DisplayName("R10: 서로 다른 두 사람이 한 사람에게 2석·3석 예매를 동시에 선물하면 하나만 204이고 나머지는 409 HOLD_LIMIT_EXCEEDED다(20회 반복)")
    void twoGiftsToOneRecipientNeverExceedFourSeats() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance();
            long[] seats = addSeats(performance, 5);
            long fromAlice = reserve(alice, performance, seats[0], seats[1]);
            long fromCarol = reserve(carol, performance, seats[2], seats[3], seats[4]);

            List<Future<MvcResult>> results = submitTogether(List.of(gift(alice, fromAlice, "Bob"), gift(carol, fromCarol, "Bob")));
            int alicesGift = status(results.get(0));
            int carolsGift = status(results.get(1));

            String what = "반복 " + round + "(2석 선물 " + alicesGift + ", 3석 선물 " + carolsGift + ")";
            assertThat(List.of(alicesGift, carolsGift)).as(what).containsExactlyInAnyOrder(204, 409);
            Future<MvcResult> rejected = alicesGift == 409 ? results.get(0) : results.get(1);
            assertThat(code(rejected)).as(what).isEqualTo("HOLD_LIMIT_EXCEEDED");
            assertThat(payments.reservationOwner(fromAlice)).as(what).isEqualTo(alicesGift == 204 ? bob : alice);
            assertThat(payments.reservationOwner(fromCarol)).as(what).isEqualTo(carolsGift == 204 ? bob : carol);
            assertThat(ownedSeats(bob, performance)).as(what + " 받는 사람의 보유 좌석 수").isLessThanOrEqualTo(4);
        }
    }

    /**
     * 받는 사람 bob이 2석 선점을 만료 1초 전에 결제하고, 모의 결제가 멈춘 동안 만료 시각이 지난다. 그동안 alice가 3석 예매를 bob에게 선물한다.
     * 선물은 bob의 사용자 행을 기다렸다가 결제가 커밋한 예매 2석을 세어 409다. 사용자 행을 잠그지 않으면 선물은 bob의 선점을 만료로 보아 세지 않고(결제의 예매는 커밋 전이라 보이지 않는다)
     * 3석을 옮겨, 결제가 커밋되면 bob은 5석이 된다(결정 0401).
     */
    @Test
    @DisplayName("R10: 받는 사람의 2석 선점 결제가 만료 시각을 넘겨 끝나는 동안 3석 예매를 그 사람에게 선물하면 결제를 기다렸다가 409 HOLD_LIMIT_EXCEEDED이고, "
            + "결제가 끝난 뒤 받는 사람은 예매 2석이다(모의 결제를 래치로 멈춤)")
    void giftWaitsForRecipientPaymentPassingExpiry() throws Exception {
        long performance = newPerformance();
        long[] seats = addSeats(performance, 5);
        Instant heldAt = clock.instant();
        long bobsHold = holdId(mockMvc.perform(hold(bob, performance, seats[0], seats[1])).andReturn());
        long fromAlice = reserve(alice, performance, seats[2], seats[3], seats[4]);
        clock.setInstant(heldAt.plus(VALIDITY).minusSeconds(1));

        FakePaymentGateway.Pause pause = paymentGateway.pauseNext();
        Future<MvcResult> paying = submit(pay(bob, bobsHold));
        assertThat(pause.awaitEntered(WAIT)).as("결제가 판정을 통과해 모의 결제에서 멈춤").isTrue();
        clock.setInstant(heldAt.plus(VALIDITY).plusSeconds(1));
        Future<MvcResult> gifting = submit(gift(alice, fromAlice, "Bob"));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, gifting);
        pause.resume();

        assertThat(status(paying)).as("결제").isEqualTo(201);
        assertThat(status(gifting)).as("선물(" + observed + ")").isEqualTo(409);
        assertThat(code(gifting)).isEqualTo("HOLD_LIMIT_EXCEEDED");
        assertThat(observed).as("선물은 결제가 쥔 받는 사람의 사용자 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(payments.reservationOwner(fromAlice)).isEqualTo(alice);
        assertThat(payments.reservationGiftedBy(fromAlice)).isNull();
        long bobsReservation = reservationId(paying.get());
        assertThat(payments.reservationOwner(bobsReservation)).isEqualTo(bob);
        assertThat(ownedSeats(bob, performance)).isEqualTo(2);
    }

    /**
     * 받는 사람이 나면 사용자 행을 잠그지 않는다(spec 2.4, 결정 0401: 400 GIFT_TO_SELF로 끝날 요청이다). 내 결제가 모의 결제에서 멈춰 내 사용자 행을 쥔 동안
     * 나에게 선물해도 기다리지 않고 끝난다. 받는 사람이 나여도 잠그면 이 선물은 결제가 끝날 때까지 기다린다.
     */
    @Test
    @DisplayName("R10: 나에게 보내는 선물은 내 사용자 행을 잠그지 않는다(내 결제가 모의 결제에서 멈춘 동안에도 기다리지 않고 400 GIFT_TO_SELF, 모의 결제를 래치로 멈춤)")
    void giftToSelfDoesNotLockOwnUserRow() throws Exception {
        long performance = newPerformance();
        long[] seats = addSeats(performance, 2);
        long reservation = reserve(alice, performance, seats[0]);
        long alicesHold = holdId(mockMvc.perform(hold(alice, performance, seats[1])).andReturn());

        FakePaymentGateway.Pause pause = paymentGateway.pauseNext();
        Future<MvcResult> paying = submit(pay(alice, alicesHold));
        assertThat(pause.awaitEntered(WAIT)).as("결제가 alice의 사용자 행을 쥔 채 모의 결제에서 멈춤").isTrue();
        Future<MvcResult> gifting = submit(gift(alice, reservation, "alice"));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, gifting);
        pause.resume();

        assertThat(observed).as("나에게 보내는 선물은 내 사용자 행을 기다리지 않는다").isEqualTo(Observed.FINISHED);
        assertThat(status(gifting)).isEqualTo(400);
        assertThat(code(gifting)).isEqualTo("GIFT_TO_SELF");
        assertThat(status(paying)).as("결제").isEqualTo(201);
        assertThat(payments.reservationOwner(reservation)).isEqualTo(alice);
        assertThat(payments.reservationGiftedBy(reservation)).isNull();
    }

    /**
     * DB에서 센 사용자의 보유 좌석 수(R2): 그 공연의 유효한 선점의 좌석 + 지금 가진 취소하지 않은 예매의 좌석. 테스트 시계의 현재 시각으로 유효를 판정한다.
     */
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

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long performanceId, long... seatIds) throws Exception {
        MvcResult held = mockMvc.perform(hold(userId, performanceId, seatIds)).andReturn();
        assertThat(held.getResponse().getStatus()).as("준비 선점").isEqualTo(201);
        MvcResult paid = mockMvc.perform(pay(userId, holdId(held))).andReturn();
        assertThat(paid.getResponse().getStatus()).as("준비 결제").isEqualTo(201);
        return reservationId(paid);
    }

    /** 같은 공연장에 같은 시작 시각의 공연은 하나뿐이므로(V6) 공연마다 시작 시각을 1초씩 다르게 둔다. */
    private long newPerformance() {
        int n = performanceCount++;
        return performances.createPerformance("선물 동시 공연 " + n, venue, STARTS_AT.plusSeconds(n), PRICE);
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
