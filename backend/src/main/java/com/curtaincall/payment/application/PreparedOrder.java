package com.curtaincall.payment.application;

import com.curtaincall.payment.domain.TossPayments.Checkout;

/** 결제 준비(spec 6.7)가 만든 주문: 주문 번호, 주문 이름, 금액, 결제창의 종류와 화면용 키. */
public record PreparedOrder(String orderId, String orderName, long amount, Checkout checkout) {
}
