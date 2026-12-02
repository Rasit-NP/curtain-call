package com.curtaincall.payment;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.confirm;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import com.curtaincall.payment.application.OrderCleanup;
import com.curtaincall.payment.domain.TossPayments.Approval;
import com.curtaincall.payment.domain.TossPayments.CancelRequest;
import com.curtaincall.payment.infra.FakeTossPayments;
import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.DatabaseLocks.Observed;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 주문 정리(spec 6.7.4, 결정 0572의 4·5번). READY인 결제 중 그 선점의 만료 시각 + 1분이 지난 것을 토스에 주문 번호로 조회해, 승인돼 있으면 전액 취소하고 닫고(CLOSED),
 * 아니면 그대로 닫는다. 조회·취소가 실패하면 READY로 두고 다음 번에 다시 한다. 선점·좌석·예매는 바꾸지 않는다. test 프로필에서는 스케줄러가 없어 테스트가 직접 부른다.
 */
class OrderCleanupTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final int PRICE = 30000;
    /** R3: 선점은 5분간 유효하다. 정리는 만료 시각 + 1분부터 한다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration VALIDITY = Duration.ofMinutes(5);
    private static final Duration GRACE = Duration.ofMinutes(1);
    private static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    private OrderCleanup cleanup;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private DatabaseLocks locks;

    private ExecutorService executor;
    private long alice;
    private long performance;
    private long a1;
    private long a2;
    private long a3;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(2);
        alice = testUsers.create("alice", "alice-password");
        long venue = performances.createVenue("정리홀");
        performance = performances.createPerformance("정리 공연", venue, STARTS_AT, PRICE);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
    }

    @AfterEach
    void tearDown() {
        toss.reset();
        executor.shutdownNow();
    }

    @Test
    @DisplayName("결제창에서 돌아오지 않은 주문은 선점 만료 시각 + 59초에는 그대로이고, + 1분부터 토스에 조회해 승인 전이면 닫는다(CLOSED). 선점·좌석은 그대로다")
    void abandonedOrderIsClosedAfterExpiryPlusOneMinute() throws Exception {
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        Instant expiresAt = clock.instant().plus(VALIDITY);

        clock.setInstant(expiresAt.plus(GRACE).minusSeconds(1));
        cleanup.run();
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("READY");
        assertThat(toss.lookups().callCount()).isZero();

        clock.setInstant(expiresAt.plus(GRACE));
        cleanup.run();

        assertThat(payments.orderStatus(order.orderId())).isEqualTo("CLOSED");
        assertThat(toss.lookups().requests()).containsExactly(order.orderId());
        assertThat(toss.cancels().callCount()).isZero();
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
        assertThat(holds.seatStatus(a1)).isEqualTo("HELD");
        assertThat(holds.seatHoldId(a1)).isEqualTo(hold);
        assertThat(payments.countReservations()).isZero();
    }

    @Test
    @DisplayName("승인 결과를 모른 채(502) 남은 주문이 토스에서 승인돼 있으면 정리가 그 결제를 전액 취소하고(토스 멱등 키 cancel-{결제 id}) 닫는다")
    void unknownApprovedOrderIsCanceledInTossAndClosed() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);
        toss.confirms().unknownNext(true);
        mockMvc.perform(confirm(order)).andExpect(status().isBadGateway());
        assertThat(toss.findApproval(order.orderId())).as("토스에서는 승인됨").isPresent();
        clock.advance(VALIDITY.plus(GRACE));

        cleanup.run();

        Object paymentId = payments.paymentRowOfOrder(order.orderId()).get("id");
        assertThat(toss.cancels().requests()).containsExactly(
                new CancelRequest("fake_" + order.orderId(), "주문 정리", "cancel-" + paymentId));
        assertThat(toss.findApproval(order.orderId())).as("토스 결제는 취소됨").isEmpty();
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("CLOSED");
        assertThat(payments.countReservations()).isZero();
        // 닫힌 주문을 같은 주문 번호로 다시 승인해도 선점이 만료돼 409이고 토스를 부르지 않는다.
        toss.confirms().declineNext();
        mockMvc.perform(confirm(order)).andExpect(status().isConflict());
        assertThat(toss.confirms().callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("404·409로 끝나 응답을 저장한 READY 주문도 닫고, 승인·거절·닫힌·환불된 결제와 만료 전 선점의 주문은 건드리지 않는다")
    void onlyExpiredReadyOrdersAreTouched() throws Exception {
        long expiring = createHold(a1);
        Order rejected = prepareOrder(alice, expiring);
        Order abandoned = prepareOrder(alice, expiring);
        long declinedHold = createHold(a2);
        Order declined = prepareOrder(alice, declinedHold);
        toss.confirms().declineNext();
        mockMvc.perform(confirm(declined)).andExpect(status().isPaymentRequired());
        clock.advance(VALIDITY);
        mockMvc.perform(confirm(rejected)).andExpect(status().isConflict());
        clock.advance(GRACE);
        long fresh = createHold(a3);
        Order waiting = prepareOrder(alice, fresh);
        toss.reset();

        cleanup.run();

        assertThat(payments.orderStatus(rejected.orderId())).isEqualTo("CLOSED");
        assertThat(payments.paymentOfOrder(rejected.orderId())).containsEntry("response_status", 409);
        assertThat(payments.orderStatus(abandoned.orderId())).isEqualTo("CLOSED");
        assertThat(payments.orderStatus(declined.orderId())).isEqualTo("FAILED");
        assertThat(payments.orderStatus(waiting.orderId())).as("선점이 아직 유효한 주문").isEqualTo("READY");
        assertThat(toss.lookups().requests()).containsExactlyInAnyOrder(rejected.orderId(), abandoned.orderId());
    }

    @Test
    @DisplayName("조회나 결제 취소의 결과를 모르면 READY로 두고 다음 번에 다시 한다. 취소가 거절되면 READY로 두고 다음 번에는 새 토스 멱등 키로 보낸다")
    void failuresAreRetriedNextTime() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);
        toss.setApproval(order.orderId(), Optional.of(new Approval("tgen_lost", PRICE)));
        clock.advance(VALIDITY.plus(GRACE));
        Object paymentId = payments.paymentRowOfOrder(order.orderId()).get("id");

        toss.lookups().unknownNext(false);
        cleanup.run();
        assertThat(payments.orderStatus(order.orderId())).as("조회 실패").isEqualTo("READY");

        toss.cancels().unknownNext(false);
        cleanup.run();
        assertThat(payments.orderStatus(order.orderId())).as("취소 결과 모름").isEqualTo("READY");

        toss.cancels().declineNext();
        cleanup.run();
        assertThat(payments.orderStatus(order.orderId())).as("취소 거절").isEqualTo("READY");

        cleanup.run();
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("CLOSED");
        assertThat(toss.cancels().requests()).extracting(CancelRequest::idempotencyKey)
                .containsExactly("cancel-" + paymentId, "cancel-" + paymentId, "cancel-" + paymentId + "-2");
        assertThat(toss.cancels().requests()).extracting(CancelRequest::paymentKey).containsOnly("tgen_lost");
    }

    @Test
    @DisplayName("한 주문의 정리가 실패해도 다른 주문은 정리한다")
    void oneFailureDoesNotStopOthers() throws Exception {
        Order first = prepareOrder(alice, createHold(a1));
        Order second = prepareOrder(alice, createHold(a2));
        clock.advance(VALIDITY.plus(GRACE));

        toss.lookups().unknownNext(false);
        cleanup.run();

        assertThat(java.util.List.of(payments.orderStatus(first.orderId()), payments.orderStatus(second.orderId())))
                .containsExactlyInAnyOrder("READY", "CLOSED");
    }

    @Test
    @DisplayName("승인이 결제 행을 잡고 있는 동안 정리는 기다렸다가 SUCCEEDED를 보고 건너뛰고, 토스 결제를 취소하지 않는다(가짜 토스 래치)")
    void cleanupWaitsForConfirmAndSkipsSucceededOrder() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);
        Instant expiresAt = clock.instant().plus(VALIDITY);
        clock.setInstant(expiresAt.minusSeconds(1));

        FakeTossPayments.Pause pause = toss.confirms().pauseNext();
        Future<MvcResult> confirming = executor.submit(() -> mockMvc.perform(confirm(order)).andReturn());
        assertThat(pause.awaitEntered(WAIT)).as("승인이 판정을 통과해 토스 승인에서 멈춤").isTrue();
        clock.setInstant(expiresAt.plus(GRACE).plusSeconds(30));
        Future<?> cleaning = executor.submit(cleanup::run);
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, cleaning);
        pause.resume();

        assertThat(confirming.get(WAIT.toSeconds(), TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(201);
        cleaning.get(WAIT.toSeconds(), TimeUnit.SECONDS);
        assertThat(observed).as("정리는 승인이 쥔 결제 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("SUCCEEDED");
        assertThat(toss.cancels().callCount()).isZero();
        assertThat(toss.findApproval(order.orderId())).isPresent();
        assertThat(payments.countReservationsOf(hold)).isEqualTo(1);
    }

    @Test
    @DisplayName("예전 결제(주문 번호 없음)와 결제 없는 선점은 정리 대상이 아니다")
    void legacyPaymentsAreNotTouched() throws Exception {
        long hold = createHold(a1);
        prepareAndConfirm(alice, hold).andExpect(status().isCreated());
        long released = createHold(a2);
        mockMvc.perform(HoldRequests.release(alice, released)).andExpect(status().isNoContent());
        clock.advance(VALIDITY.plus(GRACE));

        cleanup.run();

        assertThat(toss.lookups().callCount()).isZero();
        assertThat(payments.paymentStatusesOf(hold)).containsExactly("SUCCEEDED");
    }

    private long createHold(long... seatIds) throws Exception {
        return holdId(mockMvc.perform(hold(alice, performance, seatIds)).andExpect(status().isCreated()).andReturn());
    }
}
