package com.curtaincall.reservation.domain;

/** 예매의 상태(spec 2.1, 결정 0362). 응답에는 나오지 않는다. 결제가 승인되면 CONFIRMED, 예매 취소(R9)가 승인되면 CANCELED. */
public enum ReservationStatus {
    CONFIRMED,
    CANCELED
}
