package com.curtaincall.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 결제의 상태(spec 2.1, 2.3). 예매 취소(R9)의 모의 환불이 승인되면 그 예매의 결제가 SUCCEEDED → REFUNDED가 된다. 스프링 컨텍스트 없이 만든다. */
class PaymentTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    @DisplayName("R9: 승인된 결제(SUCCEEDED)를 환불하면 REFUNDED가 되고 예매·금액은 그대로다")
    void refundMakesSucceededPaymentRefunded() {
        Payment payment = Payment.succeeded(7L, 31L, 60000L, 5L, AT);

        payment.refund();

        assertThat(payment.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
        assertThat(payment.getReservationId()).isEqualTo(5L);
        assertThat(payment.getAmount()).isEqualTo(60000L);
    }

    @Test
    @DisplayName("R9: 거절된 결제(FAILED)와 이미 환불한 결제는 환불할 수 없다(환불은 한 번)")
    void onlySucceededPaymentCanBeRefunded() {
        Payment failed = Payment.failed(7L, 31L, 60000L, AT);
        Payment refunded = Payment.succeeded(7L, 31L, 60000L, 5L, AT);
        refunded.refund();

        assertThatThrownBy(failed::refund).isInstanceOf(IllegalStateException.class);
        assertThat(failed.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThatThrownBy(refunded::refund).isInstanceOf(IllegalStateException.class);
        assertThat(refunded.getStatus()).isEqualTo(PaymentStatus.REFUNDED);
    }
}
