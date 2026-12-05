package com.curtaincall.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 결제(주문)의 상태 전이와 저장한 승인 응답(spec 2.1, 2.3, 6.7.1, 결정 0572). 결제 준비가 READY로 만들고, 결제 승인이 SUCCEEDED·FAILED로,
 * 주문 정리가 CLOSED로, 예매 취소의 환불이 SUCCEEDED → REFUNDED로 바꾼다. 스프링 컨텍스트 없이 만든다.
 */
class PaymentTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final String ORDER_ID = "c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f";
    private static final StoredResponse CREATED = new StoredResponse(201, "{\"paymentId\":1}");
    private static final StoredResponse DECLINED = new StoredResponse(402, "{\"code\":\"PAYMENT_FAILED\"}");

    private static Payment ready() {
        return Payment.ready(7L, 31L, ORDER_ID, 60000L, AT);
    }

    @Test
    @DisplayName("결제 준비는 READY 주문(주문 번호, 금액, 만든 시각)을 만들고, 결제 키·예매·저장한 응답은 없다")
    void readyOrder() {
        Payment payment = ready();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.READY);
        assertThat(payment.getOrderId()).isEqualTo(ORDER_ID);
        assertThat(payment.getAmount()).isEqualTo(60000L);
        assertThat(payment.getUserId()).isEqualTo(7L);
        assertThat(payment.getHoldId()).isEqualTo(31L);
        assertThat(payment.getCreatedAt()).isEqualTo(AT);
        assertThat(payment.tossPaymentKey()).isEmpty();
        assertThat(payment.getReservationId()).isNull();
        assertThat(payment.storedResponse()).isEmpty();
    }

    @Test
    @DisplayName("토스 멱등 키는 승인이 confirm-{주문 번호}, 결제 취소가 cancel-{결제 id}다(결정 0571의 4번)")
    void tossIdempotencyKeys() {
        Payment payment = ready();

        assertThat(payment.confirmIdempotencyKey()).isEqualTo("confirm-" + ORDER_ID);
        assertThatThrownBy(payment::cancelIdempotencyKey).as("저장 전에는 id가 없다").isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("토스가 결제 취소를 거절하면 다음 취소는 새 토스 멱등 키 cancel-{결제 id}-2, -3 …으로 보낸다(거절이 되풀이되지 않게, 결정 0582)")
    void cancelKeyChangesAfterDecline() throws Exception {
        Payment payment = ready();
        java.lang.reflect.Field id = Payment.class.getDeclaredField("id");
        id.setAccessible(true);
        id.set(payment, 9L);

        assertThat(payment.cancelIdempotencyKey()).isEqualTo("cancel-9");
        payment.recordCancelDecline();
        assertThat(payment.cancelIdempotencyKey()).isEqualTo("cancel-9-2");
        payment.recordCancelDecline();
        assertThat(payment.cancelIdempotencyKey()).isEqualTo("cancel-9-3");
    }

    @Test
    @DisplayName("승인되면 SUCCEEDED와 토스 결제 키·승인 시각·예매가 남는다")
    void approve() {
        Payment payment = ready();

        payment.approve("tgen_key", 5L, AT.plusSeconds(60), null);

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.SUCCEEDED);
        assertThat(payment.tossPaymentKey()).contains("tgen_key");
        assertThat(payment.getApprovedAt()).isEqualTo(AT.plusSeconds(60));
        assertThat(payment.getReservationId()).isEqualTo(5L);
    }

    @Test
    @DisplayName("R10: 승인 응답의 일부 취소 가능 여부가 false인 결제만 나눠 선물할 수 없고, true·응답에 없음(null)·예전 결제는 나눌 수 있다")
    void splittableFollowsPartialCancelable() {
        Payment notPartial = ready();
        notPartial.approve("tgen_key", 5L, AT, false);
        assertThat(notPartial.isSplittable()).isFalse();

        Payment partial = ready();
        partial.approve("tgen_key", 5L, AT, true);
        assertThat(partial.isSplittable()).isTrue();

        Payment unknown = ready();
        unknown.approve("tgen_key", 5L, AT, null);
        assertThat(unknown.isSplittable()).isTrue();
        assertThat(ready().isSplittable()).isTrue();
    }

    @Test
    @DisplayName("토스가 거절하면 FAILED이고 결제 키·예매는 없다. 결과를 모른 채 남은 주문은 정리가 CLOSED로 닫는다")
    void failAndClose() {
        Payment failed = ready();
        Payment closed = ready();

        failed.fail();
        closed.close();

        assertThat(failed.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(failed.tossPaymentKey()).isEmpty();
        assertThat(failed.getReservationId()).isNull();
        assertThat(closed.getStatus()).isEqualTo(PaymentStatus.CLOSED);
    }

    @Test
    @DisplayName("READY가 아닌 주문은 승인·거절·닫기를 할 수 없다(한 주문은 한 번만 정해진다)")
    void onlyReadyOrderMoves() {
        Payment approved = ready();
        approved.approve("tgen_key", 5L, AT, null);
        Payment failed = ready();
        failed.fail();
        Payment closed = ready();
        closed.close();

        for (Payment payment : new Payment[] {approved, failed, closed}) {
            PaymentStatus before = payment.getStatus();
            assertThatThrownBy(() -> payment.approve("other", 6L, AT, null)).as("%s 승인", before).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(payment::fail).as("%s 거절", before).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(payment::close).as("%s 닫기", before).isInstanceOf(IllegalStateException.class);
            assertThat(payment.getStatus()).isEqualTo(before);
        }
        assertThat(approved.tossPaymentKey()).contains("tgen_key");
        assertThat(approved.getReservationId()).isEqualTo(5L);
    }

    @Test
    @DisplayName("R9: 승인된 결제(SUCCEEDED)를 환불하면 REFUNDED가 되고 결제 키·예매·금액은 그대로다")
    void refundMakesSucceededPaymentRefunded() {
        Payment payment = ready();
        payment.approve("tgen_key", 5L, AT, null);

        payment.refund();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.tossPaymentKey()).contains("tgen_key");
        assertThat(payment.getReservationId()).isEqualTo(5L);
        assertThat(payment.getAmount()).isEqualTo(60000L);
    }

    @Test
    @DisplayName("R9: 승인되지 않은 결제(READY, FAILED, CLOSED)와 이미 환불한 결제는 환불할 수 없다(환불은 한 번)")
    void onlySucceededPaymentCanBeRefunded() {
        Payment readyPayment = ready();
        Payment failed = ready();
        failed.fail();
        Payment closed = ready();
        closed.close();
        Payment refunded = ready();
        refunded.approve("tgen_key", 5L, AT, null);
        refunded.refund();

        for (Payment payment : new Payment[] {readyPayment, failed, closed, refunded}) {
            PaymentStatus before = payment.getStatus();
            assertThatThrownBy(payment::refund).as("%s", before).isInstanceOf(IllegalStateException.class);
            assertThat(payment.getStatus()).isEqualTo(before);
        }
    }

    @Test
    @DisplayName("R5: 승인 응답은 그 응답을 만든 요청(결제 키, 금액)과 함께 한 번만 저장하고, 같은 결제 키·금액의 요청인지 판정한다")
    void storedResponseIsSavedOnceWithItsRequest() {
        Payment payment = ready();
        payment.storeResponse("tgen_key", 60000L, CREATED);

        assertThat(payment.storedResponse()).contains(CREATED);
        assertThat(payment.isSameConfirm("tgen_key", 60000L)).isTrue();
        assertThat(payment.isSameConfirm("tgen_other", 60000L)).as("다른 결제 키").isFalse();
        assertThat(payment.isSameConfirm("tgen_key", 60001L)).as("다른 금액").isFalse();
        assertThat(payment.isSameConfirm("TGEN_KEY", 60000L)).as("대소문자를 구분한다").isFalse();

        assertThatThrownBy(() -> payment.storeResponse("tgen_key", 60000L, DECLINED)).isInstanceOf(IllegalStateException.class);
        assertThat(payment.storedResponse()).contains(CREATED);
    }

    @Test
    @DisplayName("R5: 저장한 응답이 없으면 같은 요청인지 판정할 수 없다(먼저 저장한 응답을 본다)")
    void sameConfirmNeedsStoredResponse() {
        assertThatThrownBy(() -> ready().isSameConfirm("tgen_key", 60000L)).isInstanceOf(IllegalStateException.class);
    }
}
