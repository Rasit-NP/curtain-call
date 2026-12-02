package com.curtaincall.payment.domain;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface PaymentRepository extends JpaRepository<Payment, Long> {

    /** 예매의 승인된 결제(SUCCEEDED, 환불했으면 REFUNDED). 예매 하나에 하나다(uk_payments_reservation). 예매 취소(R9)가 환불 상태로 바꾼다. */
    Optional<Payment> findByReservationId(Long reservationId);

    /**
     * 주문 번호의 결제(주문) 행을 트랜잭션이 끝날 때까지 잠그고 읽는다(결제 승인, spec 2.4, 6.7.1). PostgreSQL에서는 {@code FOR NO KEY UPDATE}다.
     * 같은 주문의 승인이 이 행에서 한 줄로 서고, 나중 요청은 앞 요청이 커밋한 저장한 응답을 읽는다. 주문 행은 결제 준비 때 이미 있으므로
     * 처음 승인끼리의 경쟁도 이 행에서 줄을 선다(결정 0572의 3번).
     *
     * <p>이 트랜잭션에서 같은 주문을 먼저 일반 조회로 읽지 않는다. 영속성 컨텍스트에 남은 이전 값이 그대로 쓰일 수 있다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.orderId = :orderId")
    Optional<Payment> lockByOrderId(String orderId);

    /** 결제 행 하나를 잠그고 읽는다(주문 정리, spec 6.7.4). 정리는 이 행 말고는 잠그지 않는다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Payment p where p.id = :id")
    Optional<Payment> lockById(long id);

    /**
     * 주문 정리의 대상(spec 6.7.4): READY인 결제 중 그 선점의 만료 시각이 cutoff와 같거나 이전인 것의 id(오름차순). 잠그지 않는다.
     * 정리는 하나씩 잠근 뒤 다시 READY인지 본다.
     */
    @Query(value = """
            SELECT p.id FROM payments p JOIN holds h ON h.id = p.hold_id
            WHERE p.status = 'READY' AND h.expires_at <= :cutoff
            ORDER BY p.id""", nativeQuery = true)
    List<Long> findReadyIdsWithHoldExpiredAtOrBefore(Instant cutoff);
}
