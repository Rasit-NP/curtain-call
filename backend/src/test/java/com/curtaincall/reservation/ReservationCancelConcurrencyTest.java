package com.curtaincall.reservation;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.confirm;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static org.assertj.core.api.Assertions.assertThat;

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
 * 예매 취소와 동시에 오는 요청(R9, R1, spec 2.4, 결정 0361). 취소는 예매 행 → 그 예매의 좌석(id 오름차순)을 잠그고, 현재 시각은 모두 잠근 뒤 읽으며,
 * 토스 결제 취소가 늦게 끝나도 잠금을 쥔 채 취소를 마친다. 같은 예매의 취소는 예매 행에서 한 줄로 서므로 환불은 한 번이다.
 *
 * <p>순서는 토스 결제 취소의 멈추기(래치)로 만든다: 취소가 판정을 통과하고 토스 결제 취소에서 멈춘 동안 다른 요청을 보내고, 그 요청이 DB 행 잠금을 기다리기 시작한 것을
 * PostgreSQL에서 확인한 뒤({@link DatabaseLocks}) 환불을 풀어 준다(결제 동시성과 같은 방법, 결정 0143). 응답과 DB 최종 상태를 함께 검증한다.
 */
class ReservationCancelConcurrencyTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R9: 시작 20분 전부터는 앱으로 취소할 수 없다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Instant DEADLINE = STARTS_AT.minus(Duration.ofMinutes(20));
    private static final int PRICE = 30000;
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final int SAME_RESERVATION_REQUESTS = 10;
    private static final int SAME_RESERVATION_REPETITIONS = 5;
    private static final int HOLDERS = 10;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private DatabaseLocks locks;

    private ExecutorService executor;
    private long venue;
    private long alice;
    private long bob;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(Math.max(SAME_RESERVATION_REQUESTS, HOLDERS) + 1);
        venue = performances.createVenue("취소동시홀");
        alice = testUsers.create("alice", "alice-password");
        bob = testUsers.create("bob", "bob-password");
    }

    @AfterEach
    void tearDown() {
        // 실패한 테스트가 멈춘 환불을 남기지 않게 푼다.
        toss.reset();
        executor.shutdownNow();
    }

    @Test
    @DisplayName("R9: 같은 예매에 취소 요청 10개가 동시에 오면 모두 204이고 토스 결제 취소는 한 번만 부른다(5회 반복)")
    void concurrentCancelsOfTheSameReservationRefundOnce() throws Exception {
        for (int round = 0; round < SAME_RESERVATION_REPETITIONS; round++) {
            long performance = newPerformance(round);
            long[] seats = addSeats(performance, 2);
            long reservation = reserve(alice, performance, seats);
            toss.clearCalls();

            // 요청 빌더는 스레드마다 따로 만든다(MockMvc의 요청 빌더는 여러 스레드가 함께 쓰면 안 된다).
            List<Future<MvcResult>> results = submitTogether(
                    IntStream.range(0, SAME_RESERVATION_REQUESTS).mapToObj(i -> cancel(alice, reservation)).toList());

            for (Future<MvcResult> result : results) {
                assertThat(status(result)).as("반복 " + round).isEqualTo(204);
            }
            assertThat(toss.cancels().callCount()).as("반복 " + round + " 토스 결제 취소 횟수").isEqualTo(1);
            assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
            assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
            for (long seat : seats) {
                assertThat(holds.seatStatus(seat)).as("반복 " + round + " 좌석 " + seat).isEqualTo("AVAILABLE");
            }
        }
    }

    /**
     * 앞 취소가 토스 결제 취소에서 멈춘 동안 같은 예매의 나중 취소가 예매 행을 기다린다. 앞 취소가 거절(402)로 끝나면 예매는 그대로이므로 나중 취소는 처음부터 판정해
     * 승인된다. 거절된 환불은 '한 번'에 세지 않는다(환불된 것이 없다).
     */
    @Test
    @DisplayName("R9: 앞 취소의 토스 결제 취소가 거절되면 그 예매를 기다리던 나중 취소는 보통처럼 처리돼 204이고 토스 결제 취소는 두 번 부른다(앞 요청을 래치로 멈춤)")
    void waitingCancelIsProcessedAfterTheFirstRefundIsDeclined() throws Exception {
        long performance = newPerformance(0);
        long[] seats = addSeats(performance, 2);
        long reservation = reserve(alice, performance, seats);

        toss.cancels().declineNext();
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> first = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("앞 취소가 판정을 통과해 토스 결제 취소에서 멈춤").isTrue();
        Future<MvcResult> second = submit(cancel(alice, reservation));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, second);
        pause.resume();

        assertThat(status(first)).as("앞 취소").isEqualTo(402);
        assertThat(code(first)).isEqualTo("REFUND_FAILED");
        assertThat(status(second)).as("나중 취소(" + observed + ")").isEqualTo(204);
        assertThat(observed).as("나중 취소는 앞 취소가 쥔 예매 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(toss.cancels().callCount()).isEqualTo(2);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
    }

    /**
     * 취소가 토스 결제 취소에서 멈춘 동안 다른 사용자가 그 좌석을 선점한다. 선점은 취소가 쥔 좌석 잠금을 기다렸다가, 취소가 승인됐으면 AVAILABLE을 읽어 201이고
     * 환불이 거절돼 되돌려졌으면 SOLD를 읽어 409다. 취소가 좌석을 잠그지 않으면 선점은 기다리지 않고 바로 409로 끝난다.
     */
    @ParameterizedTest(name = "환불 승인 {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("R9: 취소가 토스 결제 취소를 기다리는 동안 다른 사용자가 그 좌석을 선점하면 취소가 끝날 때까지 기다렸다가, 환불이 승인되면 201, 거절되면 409 SEAT_ALREADY_HELD다")
    void holdWaitsForCancelInProgress(boolean refundApproved) throws Exception {
        long performance = newPerformance(0);
        long[] seats = addSeats(performance, 2);
        long reservation = reserve(alice, performance, seats);

        if (!refundApproved) {
            toss.cancels().declineNext();
        }
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> canceling = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("취소가 판정을 통과해 토스 결제 취소에서 멈춤").isTrue();
        Future<MvcResult> bobsHold = submit(hold(bob, performance, seats[0]));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, bobsHold);
        pause.resume();

        if (refundApproved) {
            assertThat(status(canceling)).as("취소").isEqualTo(204);
            assertThat(status(bobsHold)).as("선점(" + observed + ")").isEqualTo(201);
            assertThat(holds.seatStatus(seats[0])).isEqualTo("HELD");
            assertThat(holds.seatHoldId(seats[0])).isEqualTo(holdId(bobsHold.get()));
            assertThat(holds.seatStatus(seats[1])).isEqualTo("AVAILABLE");
        } else {
            assertThat(status(canceling)).as("취소").isEqualTo(402);
            assertThat(status(bobsHold)).as("선점(" + observed + ")").isEqualTo(409);
            assertThat(code(bobsHold)).isEqualTo("SEAT_ALREADY_HELD");
            assertThat(holds.seatStatus(seats[0])).isEqualTo("SOLD");
            assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
        }
        assertThat(observed).as("선점은 취소가 쥔 좌석 잠금을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
    }

    /** 판정을 통과한 취소는 토스 결제 취소가 마감 시각(과 시작 시각)을 넘겨 끝나도 마친다. 취소 시각은 잠근 뒤 판정에 쓴 시각이다. */
    @Test
    @DisplayName("R9: 시작 20분 1초 전에 판정을 통과한 취소는 토스 결제 취소가 마감 시각을 넘겨 끝나도 204로 마친다(래치로 멈추고 시각을 옮김)")
    void cancelPassedBeforeDeadlineFinishesAfterIt() throws Exception {
        long performance = newPerformance(0);
        long[] seats = addSeats(performance, 2);
        long reservation = reserve(alice, performance, seats);
        Instant judgedAt = DEADLINE.minusSeconds(1);
        clock.setInstant(judgedAt);

        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> canceling = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("취소가 판정을 통과해 토스 결제 취소에서 멈춤").isTrue();
        clock.setInstant(STARTS_AT.plusSeconds(1));
        pause.resume();

        assertThat(status(canceling)).isEqualTo(204);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.reservationCanceledAt(reservation).toInstant()).isEqualTo(judgedAt);
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
        assertThat(holds.seatStatus(seats[0])).isEqualTo("AVAILABLE");
    }

    /**
     * 앞 취소(환불 거절로 끝남)가 예매 행을 쥔 동안 나중 취소가 마감 1초 전에 와서 기다리고, 기다리는 동안 마감 시각이 된다. 나중 취소는 잠근 뒤 읽은 현재 시각(마감)으로
     * 판정해 409다. 현재 시각을 잠금 앞에서 읽으면 마감 전 시각으로 판정해 환불을 부르고 204가 된다.
     */
    @Test
    @DisplayName("R9: 취소가 앞 요청의 잠금을 기다리는 동안 마감 시각이 지나면, 잠근 뒤의 현재 시각으로 판정해 409 CANCEL_DEADLINE_PASSED이고 토스 결제 취소를 부르지 않는다")
    void deadlinePassingWhileWaitingForLock() throws Exception {
        long performance = newPerformance(0);
        long[] seats = addSeats(performance, 2);
        long reservation = reserve(alice, performance, seats);
        clock.setInstant(DEADLINE.minusSeconds(2));

        toss.cancels().declineNext();
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> first = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("앞 취소가 토스 결제 취소에서 멈춤").isTrue();
        clock.setInstant(DEADLINE.minusSeconds(1));
        Future<MvcResult> second = submit(cancel(alice, reservation));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, second);
        clock.setInstant(DEADLINE);
        pause.resume();

        assertThat(status(first)).as("앞 취소").isEqualTo(402);
        assertThat(status(second)).as("나중 취소(" + observed + ")").isEqualTo(409);
        assertThat(code(second)).isEqualTo("CANCEL_DEADLINE_PASSED");
        assertThat(observed).as("나중 취소는 앞 취소가 쥔 예매 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(toss.cancels().callCount()).as("앞 취소의 환불 한 번뿐").isEqualTo(1);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
        assertThat(holds.seatStatus(seats[0])).isEqualTo("SOLD");
    }

    @Test
    @DisplayName("R1: 예매 취소(R9)로 풀린 좌석에 서로 다른 사용자의 선점 요청 10개가 동시에 오면 하나만 201이고 나머지는 409 SEAT_ALREADY_HELD다")
    void releasedSeatIsHeldByOnlyOne() throws Exception {
        long performance = newPerformance(0);
        long[] seats = addSeats(performance, 1);
        long reservation = reserve(alice, performance, seats);
        mockMvc.perform(cancel(alice, reservation)).andReturn();
        assertThat(holds.seatStatus(seats[0])).isEqualTo("AVAILABLE");
        List<Long> users = IntStream.range(0, HOLDERS).mapToObj(i -> testUsers.create("holder" + i, "holder-password")).toList();

        List<Future<MvcResult>> results = submitTogether(users.stream().map(user -> hold(user, performance, seats[0])).toList());

        int created = 0;
        List<Long> winners = new ArrayList<>();
        for (Future<MvcResult> result : results) {
            if (status(result) == 201) {
                created++;
                winners.add(holdId(result.get()));
            } else {
                assertThat(status(result)).isEqualTo(409);
                assertThat(code(result)).isEqualTo("SEAT_ALREADY_HELD");
            }
        }
        assertThat(created).isEqualTo(1);
        assertThat(holds.seatStatus(seats[0])).isEqualTo("HELD");
        assertThat(holds.seatHoldId(seats[0])).isEqualTo(winners.getFirst());
        assertThat(holds.countHolds(performance)).as("alice의 결제된 선점 + 이긴 선점").isEqualTo(2);
    }

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long performanceId, long... seatIds) throws Exception {
        MvcResult held = mockMvc.perform(hold(userId, performanceId, seatIds)).andReturn();
        assertThat(held.getResponse().getStatus()).as("준비 선점").isEqualTo(201);
        MvcResult paid = mockMvc.perform(confirm(prepareOrder(userId, holdId(held)))).andReturn();
        assertThat(paid.getResponse().getStatus()).as("준비 결제").isEqualTo(201);
        return reservationId(paid);
    }

    /** 같은 공연장에 같은 시작 시각의 공연은 하나뿐이므로(V6) 반복마다 시작 시각을 1초씩 다르게 둔다. 모두 마감보다 한참 뒤다. */
    private long newPerformance(int round) {
        return performances.createPerformance("취소 동시 공연 " + round, venue, STARTS_AT.plusSeconds(round), PRICE);
    }

    private long[] addSeats(long performance, int count) {
        return IntStream.rangeClosed(1, count).mapToLong(i -> performances.addSeat(performance, "A", i, 1, i)).toArray();
    }

    private Future<MvcResult> submit(RequestBuilder request) {
        return executor.submit(() -> mockMvc.perform(request).andReturn());
    }

    /** 요청을 스레드 하나씩에 맡겨 동시에 출발시킨다. */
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
