package com.curtaincall.reservation.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;

import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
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
 * 예매(spec 2.1). 결제가 승인된 선점 하나로 하나 만든다(원래 예매). 상태는 CONFIRMED로 시작하고, 예매 취소(R9)가 승인되면 CANCELED와 취소 시각을 갖는다.
 * 취소는 예매 전체만 하고(예매 안의 좌석 일부만 취소하지 않음), 취소한 예매는 지우지 않는다(결정 0362).
 *
 * <p>나눠 선물(R10, {@link #splitOff})하면 고른 좌석으로 받는 사람의 새 예매(나눠 선물로 생긴 예매)를 만들고, 이 예매는 남은 좌석과 줄어든 금액으로 남는다(결정 0661).
 * 두 예매는 같은 결제(paymentId)·선점·예매 시각을 가지고, 새 예매는 원래 예매(splitFromReservationId)를 가리킨다. 한 결제의 예매들의 금액 합은 늘 결제 금액이다(결정 0662).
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

    /**
     * 이 예매를 산 결제. 직전 판 백엔드(되돌리기)가 만든 예매는 비어 있을 수 있고, 그때는 결제의 reservation_id로 찾는다(V14).
     * 나눠 선물로 생긴 예매는 늘 있다(DB 제약 ck_reservations_split_is_gift).
     */
    @Column(name = "payment_id")
    private @Nullable Long paymentId;

    /** 나뉘어 나온 원래 예매. 나눠 선물로 생긴 예매에만 있다. */
    @Column(name = "split_from_reservation_id")
    private @Nullable Long splitFromReservationId;

    /** 토스가 이 예매(나눠 선물로 생긴 예매)의 결제 취소를 거절한 횟수(결정 0662의 3번). 원래 예매의 거절 횟수는 결제 행에 있다. */
    @Column(name = "cancel_declines", nullable = false)
    private int cancelDeclines;

    /**
     * 입장 코드(R14, spec 2.7, 결정 0702의 2번). DB 열 기본값({@code 'CC1-' + UUID 32자})이 만든다. INSERT에 넣지 않고(insertable = false) 넣은 뒤 DB가 만든 값을 읽어 온다.
     * 그래서 새 예매(결제 승인, 나눠 선물)와 직전 판 백엔드가 넣는 예매가 같은 규칙으로 값을 받는다. 엔티티는 이 값을 바꾸지 않는다(updatable = false).
     * 나누기·통째 선물의 새 값은 {@link ReservationRepository#retireEntryCode}가 DB 기본값으로 바꾼다. 이 값은 로그·예외 메시지에 남기지 않는다.
     */
    @Generated(event = EventType.INSERT)
    @Column(name = "entry_code", nullable = false, length = 36, insertable = false, updatable = false)
    private String entryCode;

    /** 입장 처리한 시각(R15). 입장 전이면 null이고, 처리한 직원과 함께 있거나 함께 없다(DB 제약 ck_reservations_check_in_pair). */
    @Column(name = "checked_in_at")
    private @Nullable Instant checkedInAt;

    /** 입장 처리한 직원(R15). 입장 전이면 null. 응답에는 나오지 않는다. */
    @Column(name = "checked_in_by_user_id")
    private @Nullable Long checkedInByUserId;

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
     * @param paymentId 승인된 결제
     */
    public static Reservation of(Hold paidHold, long amount, Instant reservedAt, String reservationNumber, long paymentId) {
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
        reservation.paymentId = paymentId;
        return reservation;
    }

    /**
     * 나눠 선물(R10, spec 2.3, 결정 0661): 고른 좌석으로 받는 사람의 새 예매를 만들어 돌려주고, 이 예매에서 그 좌석과 그 금액(1석 가격 × 고른 좌석 수)을 뺀다.
     * 새 예매는 이 예매의 결제·공연·선점·예매 시각을 가지고, 보낸 사람(지금 주인)·선물한 시각과 이 예매를 가리킨다. 이 예매의 예매번호·예매 시각·주인·상태는 그대로다.
     * 선물할 수 있는지(시작 전, 받는 사람의 4석, 일부 취소 가능 여부)는 호출하는 쪽이 잠근 뒤 판정한다. 여기서는 어떤 경우에도 깨지면 안 되는 것만 막는다.
     *
     * @param giftedSeatIds 고른 좌석. 이 예매 좌석의 일부(1석 이상, 모든 좌석은 아님)
     * @param reservationNumber 새 예매번호. 앞 8자리가 이 예매의 예매 시각의 한국 날짜다
     * @throws IllegalStateException 취소한 예매, 선물받은 예매, 받는 사람이 지금 주인, 결제를 모르는 예매({@link #linkPayment} 전), 고른 좌석이 일부가 아니면
     */
    public Reservation splitOff(Set<Long> giftedSeatIds, long recipientId, Instant giftedAt, String reservationNumber) {
        requireGiftable(recipientId);
        if (paymentId == null) {
            throw new IllegalStateException("결제를 모르는 예매는 나누지 않는다: " + id);
        }
        if (giftedSeatIds.isEmpty() || giftedSeatIds.size() >= seatIds.size() || !seatIds.containsAll(giftedSeatIds)) {
            throw new IllegalStateException("이 예매 좌석의 일부만 나눈다: " + giftedSeatIds + " / " + seatIds);
        }
        long giftedAmount = unitPrice() * giftedSeatIds.size();
        Reservation split = new Reservation();
        split.userId = recipientId;
        split.performanceId = performanceId;
        split.holdId = holdId;
        split.reservationNumber = Objects.requireNonNull(reservationNumber);
        split.amount = giftedAmount;
        split.reservedAt = reservedAt;
        split.status = ReservationStatus.CONFIRMED;
        split.giftedByUserId = userId;
        split.giftedAt = Objects.requireNonNull(giftedAt);
        split.paymentId = paymentId;
        split.splitFromReservationId = Objects.requireNonNull(id, "저장된 예매여야 한다");
        split.seatIds = new HashSet<>(giftedSeatIds);
        this.seatIds.removeAll(giftedSeatIds);
        this.amount -= giftedAmount;
        return split;
    }

    /** 1석 가격: 이 예매의 금액 ÷ 좌석 수(spec 2.2). 나누기는 1석 가격 × 좌석 수로만 옮기므로 늘 나누어떨어진다. */
    private long unitPrice() {
        // 나누는 예매는 좌석이 둘 이상이다(splitOff가 먼저 확인한다).
        if (amount % seatIds.size() != 0) {
            throw new IllegalStateException("1석 가격으로 나누어떨어지지 않는 예매다: " + id + ", " + amount + "원 / " + seatIds.size() + "석");
        }
        return amount / seatIds.size();
    }

    /**
     * 직전 판 백엔드가 결제 없이 만든 예매에 결제를 잇는다(V14의 되돌리기 호환). 이미 이어졌으면 같은 결제여야 한다.
     *
     * @throws IllegalStateException 다른 결제가 이어져 있으면
     */
    public void linkPayment(long paymentId) {
        if (this.paymentId != null && this.paymentId != paymentId) {
            throw new IllegalStateException("예매의 결제가 다르다: " + id + ", " + this.paymentId + " ≠ " + paymentId);
        }
        this.paymentId = paymentId;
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
        if (isCheckedIn()) {
            throw new IllegalStateException("입장한 예매는 취소하지 않는다: " + id);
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
        requireGiftable(recipientId);
        this.giftedByUserId = userId;
        this.giftedAt = Objects.requireNonNull(giftedAt);
        this.userId = recipientId;
    }

    private void requireGiftable(long recipientId) {
        if (status != ReservationStatus.CONFIRMED) {
            throw new IllegalStateException("취소하지 않은 예매만 선물한다: " + status);
        }
        if (isCheckedIn()) {
            throw new IllegalStateException("입장한 예매는 선물하지 않는다: " + id);
        }
        if (isGifted()) {
            throw new IllegalStateException("선물받은 예매는 다시 선물하지 않는다: " + id);
        }
        if (recipientId == userId) {
            throw new IllegalStateException("지금 주인에게는 선물하지 않는다: " + recipientId);
        }
    }

    /**
     * 입장 처리(R15, spec 2.3): 입장한 시각(잠근 뒤 읽은 현재 시각)과 처리한 직원을 남긴다. 상태·좌석·금액·입장 코드·주인은 그대로다.
     * 입장 처리할 수 있는지(판정 순서, spec 6.18)는 호출하는 쪽이 잠근 뒤 판정한다. 여기서는 어떤 경우에도 깨지면 안 되는 것만 막는다.
     *
     * @throws IllegalStateException 취소한 예매, 이미 입장한 예매면
     */
    public void checkIn(long staffUserId, Instant checkedInAt) {
        if (status != ReservationStatus.CONFIRMED) {
            throw new IllegalStateException("취소하지 않은 예매만 입장 처리한다: " + status);
        }
        if (isCheckedIn()) {
            throw new IllegalStateException("이미 입장한 예매다: " + id);
        }
        this.checkedInAt = Objects.requireNonNull(checkedInAt);
        this.checkedInByUserId = staffUserId;
    }

    /** 입장한 예매(spec 2.2): 입장 시각이 있다. 취소·선물(나눠 선물 포함)할 수 없다(409 RESERVATION_CHECKED_IN). */
    public boolean isCheckedIn() {
        return checkedInAt != null;
    }

    /** 입장 코드(R14). 로그·예외 메시지에 남기지 않는다. */
    public String getEntryCode() {
        return entryCode;
    }

    public @Nullable Instant getCheckedInAt() {
        return checkedInAt;
    }

    public @Nullable Long getCheckedInByUserId() {
        return checkedInByUserId;
    }

    /** 나눠 선물로 생긴 예매(결정 0661). 토스 멱등 키와 거절 횟수를 이 예매가 따로 가진다(결정 0662의 3번). */
    public boolean isSplit() {
        return splitFromReservationId != null;
    }

    /**
     * 이 예매를 취소할 때 토스 결제 취소에 보낼 금액(결정 0662의 2번). 나뉜 적 없는 예매(이 예매의 금액 = 결제 금액)면 null(금액 없이 전액 취소, 지금과 같다),
     * 아니면 이 예매의 금액(일부 취소)이다. 한 결제의 마지막 예매도 남은 금액 전부가 아니라 이 예매의 금액만 보낸다.
     */
    public @Nullable Long refundAmount(long paymentAmount) {
        return amount == paymentAmount ? null : amount;
    }

    /**
     * 나눠 선물로 생긴 예매의 토스 결제 취소 멱등 키(결정 0662의 3번): 처음은 {@code cancel-{결제 id}-r{예매 id}}, 토스가 거절한 뒤에는 끝에 {@code -{거절 횟수 + 1}}을 붙인다.
     * 원래 예매는 결제의 키({@code Payment#cancelIdempotencyKey})를 쓴다.
     *
     * @throws IllegalStateException 나눠 선물로 생긴 예매가 아니면
     */
    public String splitCancelIdempotencyKey() {
        if (!isSplit()) {
            throw new IllegalStateException("나눠 선물로 생긴 예매가 아니다: " + id);
        }
        return "cancel-" + paymentId + "-r" + id + (cancelDeclines == 0 ? "" : "-" + (cancelDeclines + 1));
    }

    /** 토스가 이 예매(나눠 선물로 생긴 예매)의 결제 취소를 거절했다(결정 0662의 3번). 다음 취소는 새 토스 멱등 키로 보낸다. */
    public void recordCancelDecline() {
        cancelDeclines++;
    }

    public @Nullable Long getPaymentId() {
        return paymentId;
    }

    public @Nullable Long getSplitFromReservationId() {
        return splitFromReservationId;
    }

    public int getCancelDeclines() {
        return cancelDeclines;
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
