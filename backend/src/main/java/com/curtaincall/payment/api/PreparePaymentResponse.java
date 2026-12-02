package com.curtaincall.payment.api;

import org.jspecify.annotations.Nullable;

import com.curtaincall.payment.application.PreparedOrder;

/**
 * spec 6.7 결제 준비 응답(201): {@code { orderId, orderName, amount, gateway, clientKey }}. clientKey는 가짜 결제창(FAKE)이면 null이고 항목은 빠지지 않는다.
 */
public record PreparePaymentResponse(String orderId, String orderName, long amount, String gateway, @Nullable String clientKey) {

    public static PreparePaymentResponse from(PreparedOrder order) {
        return new PreparePaymentResponse(order.orderId(), order.orderName(), order.amount(), order.checkout().gateway().name(),
                order.checkout().clientKey());
    }
}
