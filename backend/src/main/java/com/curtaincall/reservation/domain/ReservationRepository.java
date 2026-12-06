package com.curtaincall.reservation.domain;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import jakarta.persistence.LockModeType;

public interface ReservationRepository extends JpaRepository<Reservation, Long> {

    /**
     * 보유 좌석 수(R2, spec 2.2) 중 예매 몫을 셀 예매: 같은 사용자·같은 공연의 예매(취소한 예매 포함)와 좌석 목록을 한 문장으로 읽는다.
     * 취소한 예매를 빼는 것은 {@link Reservation#confirmedSeatCount}다. 결제된 선점의 좌석은 여기서만 센다(선점 몫은 ACTIVE 선점만 읽는다).
     *
     * <p>한 문장으로 읽으므로 같은 사용자의 취소가 그 사이에 커밋돼도 취소 전이나 뒤 중 하나를 본다(결정 0361).
     */
    @EntityGraph(attributePaths = "seatIds")
    @Query("select r from Reservation r where r.userId = :userId and r.performanceId = :performanceId")
    List<Reservation> findWithSeatIdsByUserIdAndPerformanceId(long userId, long performanceId);

    /** 내 예매(spec 6.8): 취소하지 않은 예매만 reservedAt 내림차순, 같으면 id 내림차순. 좌석 목록을 함께 읽는다. */
    @EntityGraph(attributePaths = "seatIds")
    @Query("""
            select r from Reservation r
            where r.userId = :userId and r.status = com.curtaincall.reservation.domain.ReservationStatus.CONFIRMED
            order by r.reservedAt desc, r.id desc""")
    List<Reservation> findWithSeatIdsByUserIdLatestFirst(long userId);

    /** 예매와 좌석 목록을 읽는다(예매 상세, spec 6.14). 잠그지 않는다. */
    @EntityGraph(attributePaths = "seatIds")
    @Query("select r from Reservation r where r.id = :id")
    Optional<Reservation> findWithSeatIdsById(long id);

    /**
     * 예매 행을 트랜잭션이 끝날 때까지 잠그고 읽는다(예매 취소, spec 2.4, 결정 0361). PostgreSQL에서는 {@code FOR NO KEY UPDATE}다.
     * 같은 예매의 취소가 이 행에서 한 줄로 서고, 나중 요청은 앞 요청이 커밋한 값(CANCELED 등)을 읽는다.
     *
     * <p>이 트랜잭션에서 같은 예매를 먼저 일반 조회로 읽지 않는다. 영속성 컨텍스트에 남은 이전 값이 그대로 쓰일 수 있다.
     * 좌석 목록(예매 좌석 행)은 잠그지 않는다. 좌석 목록을 바꾸는 나눠 선물도 이 행을 먼저 잠그므로, 잠근 뒤 처음 읽는 좌석 목록은 앞 요청이 커밋한 값이다(결정 0663).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Reservation r where r.id = :id")
    Optional<Reservation> lockById(long id);

    /**
     * 예매를 산 결제의 id(결정 0663의 2번: 취소는 잠그기 전에 결제를 읽어 결제 행부터 잠근다). 예매의 결제가 비어 있으면(직전 판 백엔드가 만든 예매, V14)
     * 결제의 reservation_id로 찾는다. 엔티티를 읽지 않으므로 뒤에 잠그며 읽는 예매에 이전 값이 남지 않는다. 예매가 없으면 비어 있다.
     */
    @Query(value = """
            SELECT COALESCE(r.payment_id, p.id) FROM reservations r LEFT JOIN payments p ON p.reservation_id = r.id
            WHERE r.id = :reservationId""", nativeQuery = true)
    Optional<Long> findPaymentIdOf(long reservationId);

    /** 같은 결제에서 나온 예매 중 이 예매가 아니고 취소하지 않은 예매가 있는지(취소의 결제 REFUNDED 판정, spec 2.3). 결제 행을 잠근 뒤 부른다. */
    @Query("""
            select count(r) > 0 from Reservation r
            where r.paymentId = :paymentId and r.id <> :reservationId
              and r.status = com.curtaincall.reservation.domain.ReservationStatus.CONFIRMED""")
    boolean existsOtherConfirmedOfPayment(long paymentId, long reservationId);

    /** 이 예매에서 나뉜 예매(취소한 예매 포함)와 좌석 목록(spec 6.15 '이미 선물함'). 원래 예매 행을 잠근 뒤 부른다. */
    @EntityGraph(attributePaths = "seatIds")
    @Query("select r from Reservation r where r.splitFromReservationId = :reservationId")
    List<Reservation> findWithSeatIdsBySplitFrom(long reservationId);

    /**
     * 넘겨받은 예매 중 결제가 나눠 선물할 수 없는 결제(승인 응답의 일부 취소 가능 여부가 false, {@code Payment#isSplittable})인 예매의 id(내 예매·예매 상세의 splittable).
     * 값이 비어 있는 결제(예전 결제, 값을 저장하기 전의 결제, 응답에 없음)는 나눌 수 있다. 예매의 결제가 비어 있으면(V14) 결제의 reservation_id로 찾는다.
     */
    @Query(value = """
            SELECT r.id FROM reservations r
            JOIN payments p ON p.id = r.payment_id OR (r.payment_id IS NULL AND p.reservation_id = r.id)
            WHERE r.id IN (:reservationIds) AND p.partial_cancelable = false""", nativeQuery = true)
    List<Long> findIdsWithUnsplittablePayment(Collection<Long> reservationIds);

    /** 예매번호가 이미 쓰였는지(취소한 예매 포함, spec 2.1). 예매번호를 만들 때 겹치면 다시 뽑는다({@link ReservationNumber#issue}). */
    boolean existsByReservationNumber(String reservationNumber);
}
