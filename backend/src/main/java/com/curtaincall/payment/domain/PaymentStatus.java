package com.curtaincall.payment.domain;

/** 결제의 상태(spec 2.1). 승인되면 SUCCEEDED, 모의 결제가 거절하면 FAILED, 그 예매를 취소해 모의 환불이 승인되면 REFUNDED(R9). */
public enum PaymentStatus {
    SUCCEEDED,
    FAILED,
    REFUNDED
}
