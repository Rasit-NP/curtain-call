package com.curtaincall.payment.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.payment.domain.PaymentGatewayException;
import com.curtaincall.payment.domain.TossPayments.Approval;
import com.curtaincall.payment.domain.TossPayments.CancelRequest;
import com.curtaincall.payment.domain.TossPayments.CancelResult;
import com.curtaincall.payment.domain.TossPayments.Checkout;
import com.curtaincall.payment.domain.TossPayments.ConfirmRequest;
import com.curtaincall.payment.domain.TossPayments.ConfirmResult;
import com.curtaincall.payment.domain.TossPayments.Gateway;

/**
 * 가짜 토스(spec 6.7.2, 결정 0573). 테스트가 아닌 프로필(local, e2e)에서는 아무것도 지정하지 않으므로 늘 승인하고, 테스트는 승인·결제 취소·조회마다 따로
 * 다음 호출 거절, 결과 모름(토스에서 처리됨·처리 안 됨), 우리 쪽 예외, 멈추기, 호출 횟수, 받은 요청, 조회 결과 지정을 쓴다. 스프링 컨텍스트 없이 만든다.
 */
class FakeTossPaymentsTest {

    private static ConfirmRequest confirm(String orderId, String paymentKey, long amount) {
        return new ConfirmRequest(orderId, paymentKey, amount, "confirm-" + orderId);
    }

    private static CancelRequest cancel(String paymentKey, long paymentId) {
        return new CancelRequest(paymentKey, "예매 취소", "cancel-" + paymentId);
    }

    @Test
    @DisplayName("결제창은 가짜 결제창(FAKE)이고 화면용 키가 없다")
    void checkoutIsFake() {
        assertThat(new FakeTossPayments().checkout()).isEqualTo(new Checkout(Gateway.FAKE, null));
    }

    @Test
    @DisplayName("아무것도 지정하지 않으면 어떤 결제 키든 요청 금액으로 승인하고, 결제 취소도 승인한다(테스트가 아닌 프로필의 동작)")
    void approvesByDefault() {
        FakeTossPayments toss = new FakeTossPayments();

        IntStream.range(0, 5).forEach(i -> assertThat(toss.confirm(confirm("order-" + i, "아무-키-" + i, 1000L * i)))
                .isEqualTo(ConfirmResult.approved(true)));
        assertThat(toss.cancel(cancel("결제창을-거치지-않은-키", 9))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.confirms().callCount()).isEqualTo(5);
        assertThat(toss.cancels().callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("조회는 가짜 토스가 승인한 주문이면 그 결제(결제 키, 금액)이고, 취소했거나 승인하지 않은 주문이면 없다")
    void findApprovalReflectsConfirmAndCancel() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-a", "key-a", 60000));

        assertThat(toss.findApproval("order-a")).contains(new Approval("key-a", 60000));
        assertThat(toss.findApproval("order-b")).isEmpty();

        toss.cancel(cancel("key-a", 1));

        assertThat(toss.findApproval("order-a")).isEmpty();
        assertThat(toss.lookups().callCount()).isEqualTo(3);
        assertThat(toss.lookups().requests()).containsExactly("order-a", "order-b", "order-a");
    }

    @Test
    @DisplayName("거절 지정은 승인과 결제 취소에 따로 걸리고 다음 한 번만이다")
    void declineNextIsPerOperationAndOneCall() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirms().declineNext();

        assertThat(toss.cancel(cancel("key", 1))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.confirm(confirm("order-1", "key-1", 100))).isEqualTo(ConfirmResult.DECLINED);
        assertThat(toss.confirm(confirm("order-2", "key-2", 100))).isEqualTo(ConfirmResult.approved(true));
        assertThat(toss.findApproval("order-1")).as("거절된 주문은 승인돼 있지 않다").isEmpty();

        toss.cancels().declineNext();

        assertThat(toss.confirm(confirm("order-3", "key-3", 100))).isEqualTo(ConfirmResult.approved(true));
        assertThat(toss.cancel(cancel("key-3", 3))).isEqualTo(CancelResult.DECLINED);
        assertThat(toss.findApproval("order-3")).as("취소가 거절된 결제는 그대로 승인돼 있다").contains(new Approval("key-3", 100));
        assertThat(toss.cancel(cancel("key-3", 4))).isEqualTo(CancelResult.CANCELED);
    }

    @Test
    @DisplayName("같은 토스 멱등 키의 두 번째 호출은 다시 처리하지 않고 처음 결과를 준다(토스의 멱등 동작). 거절도 같다")
    void sameIdempotencyKeyReplaysFirstResult() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirms().declineNext();

        assertThat(toss.confirm(confirm("order-1", "key-1", 100))).isEqualTo(ConfirmResult.DECLINED);
        assertThat(toss.confirm(confirm("order-1", "key-1", 100))).isEqualTo(ConfirmResult.DECLINED);
        assertThat(toss.confirm(confirm("order-2", "key-2", 100))).isEqualTo(ConfirmResult.approved(true));
        toss.confirms().declineNext();
        assertThat(toss.confirm(confirm("order-2", "key-2", 100))).as("다시 보낸 호출에는 거절 지정이 걸리지 않는다").isEqualTo(ConfirmResult.approved(true));

        assertThat(toss.confirms().callCount()).isEqualTo(4);
        assertThat(toss.confirms().processedCount()).as("토스가 새로 처리한 호출").isEqualTo(2);

        toss.cancels().declineNext();
        assertThat(toss.cancel(cancel("key-2", 2))).isEqualTo(CancelResult.DECLINED);
        assertThat(toss.cancel(cancel("key-2", 2))).isEqualTo(CancelResult.DECLINED);
        assertThat(toss.cancels().processedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("결과 모름(토스에서는 처리됨): 예외(결과를 모름)를 던지지만 토스에서는 승인돼 있어, 같은 토스 멱등 키로 다시 부르면 처음 승인을 준다")
    void unknownAfterProcessing() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirms().unknownNext(true);

        assertThatThrownBy(() -> toss.confirm(confirm("order-1", "key-1", 100))).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.findApproval("order-1")).contains(new Approval("key-1", 100));

        assertThat(toss.confirm(confirm("order-1", "key-1", 100))).isEqualTo(ConfirmResult.approved(true));
        assertThat(toss.confirms().callCount()).isEqualTo(2);
        assertThat(toss.confirms().processedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("결과 모름(토스에서도 처리 안 됨): 예외를 던지고 토스에도 남지 않아, 다시 부르면 처음처럼 처리한다")
    void unknownWithoutProcessing() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirms().unknownNext(false);

        assertThatThrownBy(() -> toss.confirm(confirm("order-1", "key-1", 100))).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.findApproval("order-1")).isEmpty();
        assertThat(toss.confirms().processedCount()).isZero();

        assertThat(toss.confirm(confirm("order-1", "key-1", 100))).isEqualTo(ConfirmResult.approved(true));
        assertThat(toss.confirms().processedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("결제 취소의 결과 모름도 두 갈래다: 처리됨이면 취소돼 있고 다시 부르면 처음 취소를 준다, 처리 안 됨이면 승인 그대로다")
    void unknownCancel() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 100));
        toss.confirm(confirm("order-2", "key-2", 100));

        toss.cancels().unknownNext(false);
        assertThatThrownBy(() -> toss.cancel(cancel("key-1", 1))).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.findApproval("order-1")).isPresent();

        toss.cancels().unknownNext(true);
        assertThatThrownBy(() -> toss.cancel(cancel("key-2", 2))).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.findApproval("order-2")).isEmpty();
        toss.cancels().declineNext();
        assertThat(toss.cancel(cancel("key-2", 2))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.cancels().processedCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("우리 쪽 예외(실패) 지정: 토스는 처리했고 호출은 예상하지 못한 오류(결과를 모름이 아님)로 끝난다. 같은 키로 다시 부르면 처음 결과를 준다")
    void failNextAfterProcessing() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirms().failNext();

        assertThatThrownBy(() -> toss.confirm(confirm("order-1", "key-1", 100)))
                .isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(PaymentGatewayException.class);
        assertThat(toss.confirm(confirm("order-1", "key-1", 100))).isEqualTo(ConfirmResult.approved(true));
        assertThat(toss.confirms().processedCount()).isEqualTo(1);
        assertThat(toss.confirms().callCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("받은 요청(주문 번호, 결제 키, 금액, 토스 멱등 키)을 부른 순서로 남긴다")
    void recordsRequests() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 100));
        toss.cancel(cancel("key-1", 7));

        assertThat(toss.confirms().requests()).containsExactly(new ConfirmRequest("order-1", "key-1", 100, "confirm-order-1"));
        assertThat(toss.cancels().requests()).containsExactly(new CancelRequest("key-1", "예매 취소", "cancel-7"));
    }

    @Test
    @DisplayName("조회 결과를 지정할 수 있다(주문 정리 시험): 승인돼 있음, 없음, 결과 모름")
    void lookupCanBeSpecified() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 100));

        toss.setApproval("order-2", Optional.of(new Approval("key-2", 200)));
        toss.setApproval("order-1", Optional.empty());

        assertThat(toss.findApproval("order-2")).contains(new Approval("key-2", 200));
        assertThat(toss.findApproval("order-1")).isEmpty();

        toss.lookups().unknownNext(false);
        assertThatThrownBy(() -> toss.findApproval("order-2")).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.findApproval("order-2")).isPresent();
    }

    @Test
    @DisplayName("다음 호출을 멈추게 하면 풀어 줄 때까지 결과를 돌려주지 않고, 멈춘 것을 알 수 있다. 거절 지정과 함께 쓸 수 있다")
    void pauseNextBlocksUntilResumed() throws Exception {
        FakeTossPayments toss = new FakeTossPayments();
        FakeTossPayments.Pause pause = toss.confirms().pauseNext();
        toss.confirms().declineNext();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ConfirmResult> paused = executor.submit(() -> toss.confirm(confirm("order-1", "key-1", 100)));

            assertThat(pause.awaitEntered(Duration.ofSeconds(5))).as("멈춘 지점에 들어옴").isTrue();
            assertThat(toss.confirms().callCount()).isEqualTo(1);
            Thread.sleep(50);
            assertThat(paused.isDone()).as("풀기 전에는 끝나지 않음").isFalse();
            assertThat(toss.cancel(cancel("key", 1))).as("결제 취소는 멈추지 않는다").isEqualTo(CancelResult.CANCELED);

            pause.resume();

            assertThat(paused.get(5, TimeUnit.SECONDS)).isEqualTo(ConfirmResult.DECLINED);
            assertThat(toss.confirm(confirm("order-2", "key-2", 100))).isEqualTo(ConfirmResult.approved(true));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("실패 지정과 멈추기를 함께 쓰면 그 호출은 멈췄다가 풀린 뒤에 예외를 던진다")
    void failNextWithPauseThrowsAfterResume() throws Exception {
        FakeTossPayments toss = new FakeTossPayments();
        toss.cancels().failNext();
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<CancelResult> paused = executor.submit(() -> toss.cancel(cancel("key", 1)));
            assertThat(pause.awaitEntered(Duration.ofSeconds(5))).isTrue();
            Thread.sleep(50);
            assertThat(paused.isDone()).as("풀기 전에는 끝나지 않음").isFalse();

            pause.resume();

            assertThatThrownBy(() -> paused.get(5, TimeUnit.SECONDS)).hasCauseInstanceOf(IllegalStateException.class);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("초기화하면 호출 횟수·받은 요청·지정·토스의 결제와 멱등 기록을 지우고, 멈춘 호출을 푼다")
    void resetClearsEverythingAndReleasesPausedCalls() throws Exception {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 100));
        toss.setApproval("order-9", Optional.of(new Approval("key-9", 900)));
        toss.confirms().declineNext();
        toss.cancels().unknownNext(true);
        toss.lookups().unknownNext(true);
        FakeTossPayments.Pause pause = toss.confirms().pauseNext();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<ConfirmResult> paused = executor.submit(() -> toss.confirm(confirm("order-2", "key-2", 100)));
            assertThat(pause.awaitEntered(Duration.ofSeconds(5))).isTrue();
            toss.confirms().pauseNext();
            toss.confirms().failNext();

            toss.reset();

            assertThat(paused.get(5, TimeUnit.SECONDS)).as("들어올 때 가져간 거절 지정대로 끝난다").isEqualTo(ConfirmResult.DECLINED);
            toss.reset();
            assertThat(toss.confirms().callCount()).isZero();
            assertThat(toss.confirms().requests()).isEmpty();
            assertThat(toss.findApproval("order-1")).isEmpty();
            assertThat(toss.findApproval("order-9")).isEmpty();
            assertThat(executor.submit(() -> toss.confirm(confirm("order-1", "key-1", 100))).get(5, TimeUnit.SECONDS))
                    .isEqualTo(ConfirmResult.approved(true));
            assertThat(toss.confirms().processedCount()).as("멱등 기록도 지워져 새로 처리한다").isEqualTo(1);
            assertThat(toss.cancel(cancel("key-1", 1))).isEqualTo(CancelResult.CANCELED);
        } finally {
            executor.shutdownNow();
        }
    }

    // ---- 일부 취소(결정 0662의 6번, 설계 메모 0670): 기준값은 토스 문서의 동작이다 ----

    private static CancelRequest partial(String paymentKey, String key, long amount) {
        return new CancelRequest(paymentKey, "예매 취소", key, amount);
    }

    private static CancelRequest full(String paymentKey, String key) {
        return new CancelRequest(paymentKey, "예매 취소", key);
    }

    @Test
    @DisplayName("R9: 일부 취소는 금액만큼 남은 금액을 줄이고(PARTIAL_CANCELED), 남은 금액이 0이 되면 CANCELED다. 120,000원을 60,000원씩 두 번 취소한다")
    void partialCancelReducesBalance() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 120000));

        assertThat(toss.cancel(partial("key-1", "cancel-1-r2", 60000))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.balance("key-1")).isEqualTo(60000L);
        assertThat(toss.findApproval("order-1")).as("일부 취소된 결제는 아직 승인돼 있다").isPresent();
        assertThat(toss.cancel(partial("key-1", "cancel-1", 60000))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.balance("key-1")).isZero();
        assertThat(toss.findApproval("order-1")).isEmpty();
        assertThat(toss.cancelOutcomes()).containsExactly(
                new FakeTossPayments.CancelOutcome("cancel-1-r2", "PARTIAL_CANCELED", true, 60000L),
                new FakeTossPayments.CancelOutcome("cancel-1", "CANCELED", true, 0L));
    }

    @Test
    @DisplayName("R9: 남은 금액보다 큰 일부 취소는 거절(NOT_CANCELABLE_AMOUNT)이고 남은 금액은 그대로다. 남은 금액과 같으면 취소된다")
    void partialCancelOverBalanceIsDeclined() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 120000));
        toss.cancel(partial("key-1", "cancel-1-r2", 90000));

        assertThat(toss.cancel(partial("key-1", "cancel-1", 30001))).isEqualTo(CancelResult.DECLINED);
        assertThat(toss.balance("key-1")).isEqualTo(30000L);
        assertThat(toss.cancelOutcomes()).last().isEqualTo(FakeTossPayments.CancelOutcome.declined("cancel-1", "NOT_CANCELABLE_AMOUNT"));
        assertThat(toss.cancel(partial("key-1", "cancel-1-2", 30000))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.balance("key-1")).isZero();
    }

    @Test
    @DisplayName("R9: 금액 없는 취소는 남은 금액 전부를 취소하고, 남은 금액이 0인 결제의 취소는 이미 취소된 결제(ALREADY_CANCELED_PAYMENT)로 취소다(토스 구현의 해석)")
    void fullCancelTakesRestAndSecondIsAlreadyCanceled() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 120000));
        toss.cancel(partial("key-1", "cancel-1-r2", 60000));

        assertThat(toss.cancel(full("key-1", "cancel-1"))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.balance("key-1")).isZero();
        assertThat(toss.cancel(partial("key-1", "cancel-1-r3", 30000))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.cancel(full("key-1", "cancel-1-2"))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.balance("key-1")).isZero();
        assertThat(toss.cancelOutcomes()).extracting(FakeTossPayments.CancelOutcome::code)
                .containsExactly("PARTIAL_CANCELED", "CANCELED", "ALREADY_CANCELED_PAYMENT", "ALREADY_CANCELED_PAYMENT");
    }

    @Test
    @DisplayName("R10: 일부 취소가 안 되는 결제(승인 응답 false)의 일부 취소는 거절(NOT_ALLOWED_PARTIAL_REFUND)이고, 전액 취소와 결제 금액과 같은 금액의 취소는 된다")
    void notPartialCancelablePayment() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.setPartialCancelable("order-1", false);
        toss.setPartialCancelable("order-2", false);
        toss.setPartialCancelable("order-3", null);

        assertThat(toss.confirm(confirm("order-1", "key-1", 120000))).isEqualTo(ConfirmResult.approved(false));
        assertThat(toss.confirm(confirm("order-2", "key-2", 120000))).isEqualTo(ConfirmResult.approved(false));
        assertThat(toss.confirm(confirm("order-3", "key-3", 120000))).as("응답에 없음").isEqualTo(ConfirmResult.approved(null));

        assertThat(toss.cancel(partial("key-1", "cancel-1-r2", 60000))).isEqualTo(CancelResult.DECLINED);
        assertThat(toss.balance("key-1")).isEqualTo(120000L);
        assertThat(toss.cancelOutcomes()).last().isEqualTo(FakeTossPayments.CancelOutcome.declined("cancel-1-r2", "NOT_ALLOWED_PARTIAL_REFUND"));
        assertThat(toss.cancel(full("key-1", "cancel-1"))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.cancel(partial("key-2", "cancel-2", 120000))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.cancel(partial("key-3", "cancel-3-r4", 60000))).as("응답에 없으면 흉내는 일부 취소를 받는다").isEqualTo(CancelResult.CANCELED);
    }

    @Test
    @DisplayName("R9: 같은 토스 멱등 키로 다시 보낸 일부 취소는 처음 결과를 되풀이하고 남은 금액을 다시 빼지 않는다. 다른 키면 다시 뺀다")
    void sameKeyPartialCancelIsNotDoubled() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 120000));

        toss.cancel(partial("key-1", "cancel-1-r2", 60000));
        toss.cancel(partial("key-1", "cancel-1-r2", 60000));
        assertThat(toss.balance("key-1")).isEqualTo(60000L);
        assertThat(toss.cancelOutcomes()).hasSize(1);

        toss.cancel(partial("key-1", "cancel-1-r2-2", 60000));
        assertThat(toss.balance("key-1")).as("다른 키는 두 번째 일부 취소다(서비스의 결함을 테스트가 잡는 근거)").isZero();
    }

    @Test
    @DisplayName("R9: 결과 모름 — 토스에서 처리됨이면 남은 금액이 빠지고 같은 키로 다시 보내도 다시 빼지 않는다. 처리 안 됨이면 빼지 않는다. 거절 지정과 우리 쪽 예외 지정")
    void partialCancelWithUnknownDeclineAndFail() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.confirm(confirm("order-1", "key-1", 120000));

        toss.cancels().unknownNext(false);
        assertThatThrownBy(() -> toss.cancel(partial("key-1", "cancel-1-r2", 30000))).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.balance("key-1")).isEqualTo(120000L);

        toss.cancels().unknownNext(true);
        assertThatThrownBy(() -> toss.cancel(partial("key-1", "cancel-1-r2", 30000))).isInstanceOf(PaymentGatewayException.class);
        assertThat(toss.balance("key-1")).isEqualTo(90000L);
        assertThat(toss.cancel(partial("key-1", "cancel-1-r2", 30000))).isEqualTo(CancelResult.CANCELED);
        assertThat(toss.balance("key-1")).isEqualTo(90000L);

        toss.cancels().declineNext();
        assertThat(toss.cancel(partial("key-1", "cancel-1-r3", 30000))).isEqualTo(CancelResult.DECLINED);
        assertThat(toss.balance("key-1")).as("거절이면 돈이 돌아가지 않는다").isEqualTo(90000L);

        toss.cancels().failNext();
        assertThatThrownBy(() -> toss.cancel(partial("key-1", "cancel-1-r3-2", 30000))).isInstanceOf(IllegalStateException.class);
        assertThat(toss.balance("key-1")).as("토스는 처리했는데 우리 저장이 되돌려진 경우").isEqualTo(60000L);
    }

    @Test
    @DisplayName("엄격 모드(통합 테스트)에서는 가짜 토스가 승인하지 않은 결제의 취소가 예외(500)로 끝나고, 엄격 모드가 아니면(local·e2e) 취소를 승인한다")
    void unknownPaymentStrictAndLenient() {
        FakeTossPayments strict = new FakeTossPayments();
        strict.strictPayments(true);
        assertThatThrownBy(() -> strict.cancel(full("모르는-키", "cancel-1"))).isInstanceOf(IllegalStateException.class)
                .isNotInstanceOf(PaymentGatewayException.class);
        assertThat(strict.balance("모르는-키")).isNull();

        FakeTossPayments lenient = new FakeTossPayments();
        assertThat(lenient.cancel(partial("처음-본-키", "cancel-2-r3", 30000))).isEqualTo(CancelResult.CANCELED);
        assertThat(lenient.cancel(partial("처음-본-키", "cancel-2", 30000))).as("금액을 모르므로 넘는지 판정하지 않는다").isEqualTo(CancelResult.CANCELED);
        assertThat(lenient.cancel(full("처음-본-키", "cancel-2-2"))).isEqualTo(CancelResult.CANCELED);
        assertThat(lenient.cancelOutcomes()).last().extracting(FakeTossPayments.CancelOutcome::code).isEqualTo("CANCELED");
        assertThat(lenient.cancel(full("처음-본-키", "cancel-2-3"))).isEqualTo(CancelResult.CANCELED);
        assertThat(lenient.cancelOutcomes()).last().extracting(FakeTossPayments.CancelOutcome::code).isEqualTo("ALREADY_CANCELED_PAYMENT");
    }

    @Test
    @DisplayName("초기화하면 결제별 남은 금액, 일부 취소 가능 여부 지정, 처리한 취소의 기록을 지운다(엄격 모드는 그대로)")
    void resetClearsLedgers() {
        FakeTossPayments toss = new FakeTossPayments();
        toss.strictPayments(true);
        toss.setPartialCancelable("order-1", false);
        toss.confirm(confirm("order-1", "key-1", 120000));
        toss.cancel(full("key-1", "cancel-1"));

        toss.reset();

        assertThat(toss.balance("key-1")).isNull();
        assertThat(toss.cancelOutcomes()).isEmpty();
        assertThat(toss.confirm(confirm("order-1", "key-1", 120000))).isEqualTo(ConfirmResult.approved(true));
        toss.reset();
        assertThatThrownBy(() -> toss.cancel(full("key-1", "cancel-1"))).isInstanceOf(IllegalStateException.class);
    }
}
