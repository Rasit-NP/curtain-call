package com.curtaincall.payment.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.payment.domain.PaymentGateway;
import com.curtaincall.payment.domain.RefundGateway.Request;
import com.curtaincall.payment.domain.RefundGateway.Result;

/**
 * 모의 환불(spec 6.7.3). 테스트가 아닌 프로필에서는 아무것도 지정하지 않으므로 늘 승인하고, 테스트는 다음 호출 거절, 다음 호출 실패, 호출 횟수, 멈추기,
 * 받은 요청(환불 금액)을 쓴다. 모의 결제와 설정을 나누지 않으면 '다음 결제 거절'이 환불에 쓰일 수 있으므로 따로 센다. 스프링 컨텍스트 없이 만든다.
 */
class FakeRefundGatewayTest {

    private static final Request REQUEST = new Request(7L, 5L, 60000L);

    @Test
    @DisplayName("아무것도 지정하지 않으면 몇 번을 불러도 모두 승인한다(테스트가 아닌 프로필의 동작)")
    void approvesByDefault() {
        FakeRefundGateway gateway = new FakeRefundGateway();

        IntStream.range(0, 5).forEach(i -> assertThat(gateway.refund(REQUEST)).isEqualTo(Result.APPROVED));
    }

    @Test
    @DisplayName("다음 호출을 거절로 지정하면 그 한 번만 거절하고, 그 뒤로는 다시 승인한다")
    void declineNextAppliesToOneCall() {
        FakeRefundGateway gateway = new FakeRefundGateway();

        gateway.declineNext();

        assertThat(gateway.refund(REQUEST)).isEqualTo(Result.DECLINED);
        assertThat(gateway.refund(REQUEST)).isEqualTo(Result.APPROVED);
    }

    @Test
    @DisplayName("호출 횟수와 받은 요청을 남기고, 초기화하면 호출 횟수·받은 요청·거절 지정이 지워진다")
    void countsCallsRecordsRequestsAndResets() {
        FakeRefundGateway gateway = new FakeRefundGateway();
        assertThat(gateway.callCount()).isZero();
        gateway.refund(REQUEST);
        gateway.declineNext();
        gateway.refund(new Request(8L, 6L, 25000L));
        assertThat(gateway.callCount()).isEqualTo(2);
        assertThat(gateway.requests()).containsExactly(REQUEST, new Request(8L, 6L, 25000L));

        gateway.declineNext();
        gateway.reset();

        assertThat(gateway.callCount()).isZero();
        assertThat(gateway.requests()).isEmpty();
        assertThat(gateway.refund(REQUEST)).isEqualTo(Result.APPROVED);
        assertThat(gateway.callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("모의 결제와 지정·호출 횟수를 나눈다: 환불 거절 지정은 결제에 쓰이지 않고, 결제는 환불 호출 횟수에 들지 않는다")
    void separateFromPaymentGateway() {
        FakeRefundGateway refunds = new FakeRefundGateway();
        FakePaymentGateway payments = new FakePaymentGateway();

        refunds.declineNext();

        assertThat(payments.pay(new PaymentGateway.Request(7L, 31L, 60000L))).isEqualTo(PaymentGateway.Result.APPROVED);
        assertThat(refunds.callCount()).isZero();
        assertThat(refunds.refund(REQUEST)).isEqualTo(Result.DECLINED);
        assertThat(payments.callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("다음 호출을 멈추게 하면 그 호출은 풀어 줄 때까지 결과를 돌려주지 않고, 멈춘 것을 알 수 있다. 거절 지정과 함께 쓸 수 있다")
    void pauseNextBlocksUntilResumed() throws Exception {
        FakeRefundGateway gateway = new FakeRefundGateway();
        FakeRefundGateway.Pause pause = gateway.pauseNext();
        gateway.declineNext();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<Result> paused = executor.submit(() -> gateway.refund(REQUEST));

            assertThat(pause.awaitEntered(Duration.ofSeconds(5))).as("멈춘 지점에 들어옴").isTrue();
            assertThat(gateway.callCount()).isEqualTo(1);
            Thread.sleep(50);
            assertThat(paused.isDone()).as("풀기 전에는 끝나지 않음").isFalse();

            pause.resume();

            assertThat(paused.get(5, TimeUnit.SECONDS)).isEqualTo(Result.DECLINED);
            assertThat(gateway.refund(REQUEST)).isEqualTo(Result.APPROVED);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("다음 호출을 실패로 지정하면 그 한 번만 예외를 던지고(예상하지 못한 오류), 그 뒤로는 다시 승인한다")
    void failNextAppliesToOneCall() {
        FakeRefundGateway gateway = new FakeRefundGateway();

        gateway.failNext();

        assertThatThrownBy(() -> gateway.refund(REQUEST)).isInstanceOf(IllegalStateException.class);
        assertThat(gateway.callCount()).isEqualTo(1);
        assertThat(gateway.refund(REQUEST)).isEqualTo(Result.APPROVED);
    }

    @Test
    @DisplayName("초기화하면 멈춘 호출을 풀고 아직 쓰지 않은 멈추기 지정을 지운다")
    void resetReleasesPausedCalls() throws Exception {
        FakeRefundGateway gateway = new FakeRefundGateway();
        FakeRefundGateway.Pause pause = gateway.pauseNext();
        ExecutorService executor = Executors.newSingleThreadExecutor();
        try {
            Future<Result> paused = executor.submit(() -> gateway.refund(REQUEST));
            assertThat(pause.awaitEntered(Duration.ofSeconds(5))).isTrue();
            gateway.pauseNext();

            gateway.reset();

            assertThat(paused.get(5, TimeUnit.SECONDS)).isEqualTo(Result.APPROVED);
            assertThat(executor.submit(() -> gateway.refund(REQUEST)).get(5, TimeUnit.SECONDS)).isEqualTo(Result.APPROVED);
        } finally {
            executor.shutdownNow();
        }
    }
}
