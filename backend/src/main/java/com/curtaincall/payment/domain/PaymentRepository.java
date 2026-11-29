package com.curtaincall.payment.domain;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** 예매의 승인된 결제(SUCCEEDED, 환불했으면 REFUNDED). 예매 하나에 하나다(uk_payments_reservation). 예매 취소(R9)가 환불 상태로 바꾼다. */
    Optional<Payment> findByReservationId(Long reservationId);
}
