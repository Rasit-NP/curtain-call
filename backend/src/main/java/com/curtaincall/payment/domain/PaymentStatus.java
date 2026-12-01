package com.curtaincall.payment.domain;

/**
 * 결제(주문)의 상태(spec 2.1, 2.3, 결정 0572). 응답에는 나오지 않는다.
 *
 * <ul>
 *   <li>READY: 결제 준비가 만든 주문(승인 전). 토스 결제창에 있거나, 승인이 거부(404, 409)됐거나, 결과를 모른 채 끝났다.</li>
 *   <li>SUCCEEDED: 토스가 승인해 예매가 생김. 예전 결제(모의 결제)의 승인도 이 상태다.</li>
 *   <li>FAILED: 토스가 승인을 거절함. 예전 결제의 거절도 이 상태다.</li>
 *   <li>CLOSED: 승인 없이 닫힘(주문 정리, spec 6.7.4).</li>
 *   <li>REFUNDED: 예매를 취소해 환불이 승인됨(R9).</li>
 * </ul>
 */
public enum PaymentStatus {
    READY,
    SUCCEEDED,
    FAILED,
    CLOSED,
    REFUNDED
}
