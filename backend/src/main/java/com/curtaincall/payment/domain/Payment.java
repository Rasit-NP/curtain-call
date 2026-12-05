package com.curtaincall.payment.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * 결제(spec 2.1). 토스 결제에서는 결제 행이 곧 주문이다(결정 0572): 결제 준비마다 READY로 하나 생기고({@link #ready}), 결제 승인이 SUCCEEDED·FAILED로,
 * 주문 정리가 CLOSED로, 예매 취소의 환불이 SUCCEEDED → REFUNDED로 바꾼다(spec 2.3).
 *
 * <ul>
 *   <li>주문 번호(orderId): 서버가 만든 UUID. 토스에 보내는 주문 번호이자 결제 승인의 멱등 키다(R5, spec 6.7.1).</li>
 *   <li>저장한 승인 응답: 결제 승인이 처리한 결과(201, 402, 404, 409)의 응답과 그 응답을 만든 요청(결제 키, 금액). 같은 주문 번호로 다시 보낸 요청은
 *       이 값으로 처음과 같은 응답을 받는다. 한 번만 저장한다.</li>
 *   <li>토스로 바꾸기 전의 결제(예전 결제)는 주문 번호·결제 키·저장한 응답이 없다. 그 예매를 취소하면 토스를 부르지 않고 환불을 승인한다(spec 6.7.3).</li>
 * </ul>
 *
 * <p>DB 제약(V4, V10, V12)이 같은 모양을 지킨다: 승인된 결제(SUCCEEDED, REFUNDED)에만 예매가 있고, 승인된 토스 결제에만 결제 키가 있다.
 */
@Entity
@Table(name = "payments")
public class Payment {

    private static final String CONFIRM_KEY_PREFIX = "confirm-";
    private static final String CANCEL_KEY_PREFIX = "cancel-";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private long userId;

    @Column(name = "hold_id", nullable = false)
    private long holdId;

    @Column(name = "order_id", length = 64)
    private @Nullable String orderId;

    @Column(nullable = false)
    private long amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status;

    @Column(name = "reservation_id")
    private @Nullable Long reservationId;

    @Column(name = "payment_key", length = 200)
    private @Nullable String paymentKey;

    @Column(name = "approved_at")
    private @Nullable Instant approvedAt;

    @Column(name = "confirm_payment_key", length = 200)
    private @Nullable String confirmPaymentKey;

    @Column(name = "confirm_amount")
    private @Nullable Long confirmAmount;

    @Column(name = "response_status")
    private @Nullable Integer responseStatus;

    @Column(name = "response_body")
    private @Nullable String responseBody;

    @Column(name = "cancel_declines", nullable = false)
    private int cancelDeclines;

    /** 승인 응답의 일부 취소 가능 여부(isPartialCancelable, 결정 0662의 1번). 예전 결제·응답에 없음·이 값을 저장하기 전의 결제는 비어 있다. */
    @Column(name = "partial_cancelable")
    private @Nullable Boolean partialCancelable;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected Payment() {
    }

    private Payment(long userId, long holdId, String orderId, long amount, Instant createdAt) {
        this.userId = userId;
        this.holdId = holdId;
        this.orderId = Objects.requireNonNull(orderId);
        this.amount = amount;
        this.status = PaymentStatus.READY;
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    /**
     * 결제 준비(spec 6.7, 2.3): READY 주문.
     *
     * @param amount 결제 금액(공연 가격 × 선점 좌석 수, spec 2.2). 결제 승인은 요청 금액이 이 값과 같을 때만 토스 승인을 부른다
     */
    public static Payment ready(long userId, long holdId, String orderId, long amount, Instant createdAt) {
        return new Payment(userId, holdId, orderId, amount, createdAt);
    }

    /**
     * 토스가 승인함(spec 2.3): READY → SUCCEEDED와 토스 결제 키·승인 시각·만든 예매·일부 취소 가능 여부.
     *
     * @param partialCancelable 승인 응답의 isPartialCancelable. 응답에 없으면 null
     * @throws IllegalStateException READY가 아니면(한 주문은 한 번만 정해진다)
     */
    public void approve(String paymentKey, long reservationId, Instant approvedAt, @Nullable Boolean partialCancelable) {
        requireReady("승인");
        this.partialCancelable = partialCancelable;
        this.status = PaymentStatus.SUCCEEDED;
        this.paymentKey = Objects.requireNonNull(paymentKey);
        this.reservationId = reservationId;
        this.approvedAt = Objects.requireNonNull(approvedAt);
    }

    /**
     * 토스가 승인을 거절함(spec 2.3): READY → FAILED. 선점은 그대로이고, 다시 결제하려면 결제 준비부터 한다(새 주문).
     *
     * @throws IllegalStateException READY가 아니면
     */
    public void fail() {
        requireReady("거절");
        this.status = PaymentStatus.FAILED;
    }

    /**
     * 주문 정리(spec 6.7.4): READY → CLOSED. 토스에서 승인돼 있었으면 정리가 먼저 토스 결제를 취소했다.
     *
     * @throws IllegalStateException READY가 아니면
     */
    public void close() {
        requireReady("닫기");
        this.status = PaymentStatus.CLOSED;
    }

    /**
     * 예매 취소의 환불이 승인됨(R9, spec 2.3): SUCCEEDED → REFUNDED. 예매(reservationId)·결제 키·금액은 그대로 남는다.
     * 같은 예매의 취소는 예매 행에서 한 줄로 서므로(결정 0361) 환불은 한 번이다.
     *
     * @throws IllegalStateException 승인된 결제(SUCCEEDED)가 아니면(승인 전·거절·닫힌 결제, 이미 환불한 결제)
     */
    public void refund() {
        if (status != PaymentStatus.SUCCEEDED) {
            throw new IllegalStateException("승인된 결제만 환불한다: " + status);
        }
        this.status = PaymentStatus.REFUNDED;
    }

    /** 저장한 승인 응답. 처리한 승인이 없으면 없다. */
    public Optional<StoredResponse> storedResponse() {
        // 상태와 본문은 함께 저장한다(storeResponse, DB 제약 ck_payments_response_together).
        if (responseStatus == null) {
            return Optional.empty();
        }
        return Optional.of(new StoredResponse(responseStatus, Objects.requireNonNull(responseBody)));
    }

    /**
     * 다시 보낸 승인 요청이 저장한 응답을 만든 요청과 같은지(spec 6.7.1). 결제 키는 받은 문자열 그대로 비교한다.
     *
     * @throws IllegalStateException 저장한 응답이 없으면
     */
    public boolean isSameConfirm(String paymentKey, long amount) {
        // 요청의 결제 키와 금액은 응답과 함께 저장한다(storeResponse, DB 제약 ck_payments_response_together).
        if (confirmAmount == null) {
            throw new IllegalStateException("저장한 승인 응답이 없는 주문이다: " + orderId);
        }
        return paymentKey.equals(confirmPaymentKey) && confirmAmount == amount;
    }

    /**
     * 처리한 승인의 응답을 그 요청(결제 키, 금액)과 함께 저장한다(spec 6.7.1). 한 번만 저장한다.
     *
     * @throws IllegalStateException 이미 저장했으면
     */
    public void storeResponse(String paymentKey, long amount, StoredResponse response) {
        if (responseStatus != null) {
            throw new IllegalStateException("이미 승인 응답을 저장한 주문이다: " + orderId);
        }
        this.confirmPaymentKey = Objects.requireNonNull(paymentKey);
        this.confirmAmount = amount;
        this.responseStatus = response.status();
        this.responseBody = response.body();
    }

    /** 승인한 토스 결제 키. 승인 전·거절·닫힌 주문과 예전 결제(모의 결제)는 없다. 예매 취소는 이 키가 있을 때만 토스 결제를 취소한다(spec 6.7.3). */
    public Optional<String> tossPaymentKey() {
        return Optional.ofNullable(paymentKey);
    }

    /** 토스 승인의 멱등 키 {@code confirm-{주문 번호}}(결정 0571의 4번). 같은 주문을 다시 승인하면 같은 키라 토스에서 두 번 승인되지 않는다. */
    public String confirmIdempotencyKey() {
        return CONFIRM_KEY_PREFIX + Objects.requireNonNull(orderId, "주문 번호가 없는 결제(예전 결제)다");
    }

    /**
     * 토스 결제 취소의 멱등 키(결정 0571의 4번, 0582): 처음은 {@code cancel-{결제 id}}, 토스가 거절한 뒤에는 {@code cancel-{결제 id}-2}, {@code -3} …이다.
     * 결과를 모를 때(502)는 거절 횟수가 그대로라 같은 키로 다시 보내 토스에서 두 번 취소되지 않는다. 거절은 토스가 처리해 답한 결과라 새 키로 다시 보내고,
     * 전액 취소는 한 번만 되므로(이미 취소된 결제는 토스가 알려 준다) 두 번 환불되지 않는다.
     *
     * @throws IllegalStateException 저장 전(id 없음)
     */
    public String cancelIdempotencyKey() {
        if (id == null) {
            throw new IllegalStateException("저장하지 않은 결제다");
        }
        return CANCEL_KEY_PREFIX + id + (cancelDeclines == 0 ? "" : "-" + (cancelDeclines + 1));
    }

    /**
     * 이 결제의 예매를 나눠 선물할 수 있는지(결정 0662의 1번, 응답의 splittable). 승인 응답이 일부 취소가 안 된다고 한 결제(false)만 막는다.
     * 비어 있으면(예전 결제, 값을 저장하기 전의 결제, 응답에 없음) 나눌 수 있다고 본다.
     */
    public boolean isSplittable() {
        return !Boolean.FALSE.equals(partialCancelable);
    }

    /** 토스가 이 결제의 취소를 거절했다(결정 0582). 다음 취소는 새 토스 멱등 키로 보낸다. 결제의 상태는 바꾸지 않는다. */
    public void recordCancelDecline() {
        cancelDeclines++;
    }

    private void requireReady(String action) {
        if (status != PaymentStatus.READY) {
            throw new IllegalStateException("READY인 주문만 " + action + "한다: " + status);
        }
    }

    public Long getId() {
        return id;
    }

    public long getUserId() {
        return userId;
    }

    public long getHoldId() {
        return holdId;
    }

    public @Nullable String getOrderId() {
        return orderId;
    }

    public long getAmount() {
        return amount;
    }

    public PaymentStatus getStatus() {
        return status;
    }

    public @Nullable Long getReservationId() {
        return reservationId;
    }

    public @Nullable Instant getApprovedAt() {
        return approvedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
