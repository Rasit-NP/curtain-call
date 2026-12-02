package com.curtaincall.reservation.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.curtaincall.hold.domain.Hold;
import com.curtaincall.hold.domain.HoldStatus;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

/**
 * 예매(spec 2.1). 결제가 승인된 선점 하나로 하나 만든다. 상태는 CONFIRMED로 시작하고, 예매 취소(R9)가 승인되면 CANCELED와 취소 시각을 갖는다.
 * 취소는 예매 전체만 하고(부분 취소 없음), 취소한 예매는 지우지 않는다(결정 0362).
 *
 * <p>userId는 지금 이 예매를 가진 사용자다. 처음에는 결제한 사용자이고, 선물하면(R10) 받는 사람으로 바뀌며 보낸 사람과 선물한 시각이 생긴다(결정 0402).
 * 내 예매·예매 상세·취소의 주인 확인과 보유 좌석 수(R2)가 모두 userId로 예매를 찾으므로, 선물한 예매는 받는 사람 쪽에서 세고 보이며 보낸 사람 쪽에서 빠진다.
 * 결제한 사용자는 결제(Payment.userId)에 남고, 취소의 환불은 그 결제로 한다(spec 6.7.3).
 *
 * <ul>
 *   <li>좌석은 선점의 좌석 묶음을 그대로 옮긴다. 결제된 선점의 좌석은 보유 좌석 수(R2)에서 예매로 한 번만 센다. 취소한 예매의 좌석은 세지 않는다(spec 2.2).</li>
 *   <li>사용자·공연·선점은 id로만 가진다(선점과 같은 방식, 결정 0070). 공연 정보는 응답을 만들 때 공연 조회로 읽는다.</li>
 *   <li>예매번호({@link ReservationNumber})는 모든 예매(취소한 예매 포함)에서 고유하다(DB 유니크 제약).</li>
 *   <li>좌석 하나는 취소하지 않은 예매 하나에만 들어간다(DB 제약, 결정 0370). 예매 좌석 행의 예매 상태는 DB가 이 예매의 상태를 따라 바꾼다.</li>
 * </ul>
 */
@Entity
@Table(name = "reservations")
public class Reservation {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "performance_id", nullable = false)
    private long performanceId;

    @Column(name = "hold_id", nullable = false)
    private long holdId;

    @Column(name = "reservation_number", nullable = false, length = 19)
    private String reservationNumber;

    @Column(nullable = false)
    private long amount;

    @Column(name = "reserved_at", nullable = false)
    private Instant reservedAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ReservationStatus status;

    @Column(name = "canceled_at")
    private @Nullable Instant canceledAt;

    /** 보낸 사람(R10). 선물하면 생기고, 선물한 시각과 함께 있거나 함께 없다(DB 제약, 결정 0410). */
    @Column(name = "gifted_by_user_id")
    private @Nullable Long giftedByUserId;

    @Column(name = "gifted_at")
    private @Nullable Instant giftedAt;

    @ElementCollection
    @CollectionTable(name = "reservation_seats", joinColumns = @JoinColumn(name = "reservation_id"))
    @Column(name = "seat_id", nullable = false)
    private Set<Long> seatIds = new HashSet<>();

    protected Reservation() {
    }

    /**
     * 결제가 승인된 선점으로 예매를 만든다(spec 2.3). 선점은 이미 PAID여야 한다({@link Hold#pay}). 좌석은 선점의 묶음이고 상태는 CONFIRMED다.
     *
     * @param amount 결제 금액(spec 2.2, {@link Hold#amount})
     * @param reservedAt 예매 시각. 결제가 만료를 판정한 시각이다(결정 0140)
     * @param reservationNumber 예매번호({@link ReservationNumber#issue}). 앞 8자리가 reservedAt의 한국 날짜다
     */
    public static Reservation of(Hold paidHold, long amount, Instant reservedAt, String reservationNumber) {
        if (paidHold.getStatus() != HoldStatus.PAID) {
            throw new IllegalStateException("결제된 선점으로만 예매를 만든다: " + paidHold.getStatus());
        }
        Reservation reservation = new Reservation();
        reservation.userId = paidHold.getUserId();
        reservation.performanceId = paidHold.getPerformanceId();
        reservation.holdId = Objects.requireNonNull(paidHold.getId(), "저장된 선점이어야 한다");
        reservation.amount = amount;
        reservation.reservedAt = Objects.requireNonNull(reservedAt);
        reservation.seatIds = new HashSet<>(paidHold.getSeatIds());
        reservation.reservationNumber = Objects.requireNonNull(reservationNumber);
        reservation.status = ReservationStatus.CONFIRMED;
        return reservation;
    }

    /**
     * 보유 좌석 수(R2, spec 2.2) 중 예매 몫: 넘겨받은 예매 중 취소하지 않은 예매의 좌석 수. 취소한 예매(R9)의 좌석은 세지 않는다.
     * 같은 사용자·같은 공연의 예매만 넘기는 것은 호출하는 쪽의 몫이다.
     */
    public static long confirmedSeatCount(Collection<Reservation> reservations) {
        return reservations.stream()
                .filter(reservation -> !reservation.isCanceled())
                .mapToLong(reservation -> reservation.seatIds.size())
                .sum();
    }

    /**
     * 취소 승인(R9, spec 2.3): CONFIRMED → CANCELED, 취소 시각은 잠근 뒤 읽은 현재 시각이다. 좌석·결제는 호출하는 쪽이 함께 바꾼다.
     * 이미 취소한 예매는 다시 취소하지 않는다(취소 요청은 잠근 뒤 {@link #isCanceled}를 보고 환불 없이 끝낸다).
     *
     * @throws IllegalStateException 이미 취소한 예매면
     */
    public void cancel(Instant canceledAt) {
        if (status != ReservationStatus.CONFIRMED) {
            throw new IllegalStateException("취소하지 않은 예매만 취소한다: " + status);
        }
        this.status = ReservationStatus.CANCELED;
        this.canceledAt = Objects.requireNonNull(canceledAt);
    }

    /** 취소한 예매(spec 2.2). 내 예매·예매 상세에 나오지 않고 보유 좌석 수에 들지 않으며, 그 좌석은 다시 선점·판매할 수 있다. */
    public boolean isCanceled() {
        return status == ReservationStatus.CANCELED;
    }

    /**
     * 선물(R10, spec 2.3): 주인(userId)을 받는 사람으로 바꾸고 보낸 사람(지금 주인)과 선물한 시각(잠근 뒤 읽은 현재 시각)을 남긴다.
     * 상태·좌석·금액·예매번호·예매 시각은 그대로이고, 결제(저장한 승인 응답 포함)·선점·좌석은 바꾸지 않는다(결정 0402).
     * 선물할 수 있는지(시작 전, 받는 사람의 4석)는 호출하는 쪽이 잠근 뒤 판정한다. 여기서는 어떤 경우에도 깨지면 안 되는 것만 막는다.
     *
     * @throws IllegalStateException 취소한 예매, 이미 선물받은 예매(다시 선물 없음), 받는 사람이 지금 주인이면
     */
    public void giftTo(long recipientId, Instant giftedAt) {
        if (status != ReservationStatus.CONFIRMED) {
            throw new IllegalStateException("취소하지 않은 예매만 선물한다: " + status);
        }
        if (isGifted()) {
            throw new IllegalStateException("선물받은 예매는 다시 선물하지 않는다: " + id);
        }
        if (recipientId == userId) {
            throw new IllegalStateException("지금 주인에게는 선물하지 않는다: " + recipientId);
        }
        this.giftedByUserId = userId;
        this.giftedAt = Objects.requireNonNull(giftedAt);
        this.userId = recipientId;
    }

    /** 선물받은 예매(spec 2.2): 보낸 사람이 있다. 다시 선물할 수 없다(409 REGIFT_NOT_ALLOWED). */
    public boolean isGifted() {
        return giftedByUserId != null;
    }

    /** 보낸 사람(R10). 선물받은 예매가 아니면 null. 다시 선물이 없으므로 늘 결제한 사용자다(spec 2.1). */
    public @Nullable Long getGiftedByUserId() {
        return giftedByUserId;
    }

    /** 선물한 시각(R10). 선물받은 예매가 아니면 null. 응답에는 나오지 않는다(spec 2.3). */
    public @Nullable Instant getGiftedAt() {
        return giftedAt;
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public long getPerformanceId() {
        return performanceId;
    }

    public long getHoldId() {
        return holdId;
    }

    public String getReservationNumber() {
        return reservationNumber;
    }

    public long getAmount() {
        return amount;
    }

    public Instant getReservedAt() {
        return reservedAt;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public @Nullable Instant getCanceledAt() {
        return canceledAt;
    }

    public Set<Long> getSeatIds() {
        return Collections.unmodifiableSet(seatIds);
    }
}
