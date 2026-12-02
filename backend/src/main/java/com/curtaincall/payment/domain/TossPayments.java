package com.curtaincall.payment.domain;

import java.util.Objects;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

/**
 * 토스페이먼츠 연동(spec 6.7, 6.7.2, 6.7.3, 6.7.4): 결제 승인, 결제 취소(전액), 주문 번호로 조회. 실제 돈이 오가는 결제는 하지 않는다(테스트 키만, spec 6.7.5).
 *
 * <p>구현은 둘이고 프로필로만 고른다(바꾸는 설정은 없다, 결정 0571의 7번·0573): prod는 토스 테스트 모드({@code payment.infra.TossPaymentsClient}),
 * 그 밖(local, e2e, test)은 가짜 토스({@code payment.infra.FakeTossPayments}).
 *
 * <p>결과가 셋이다.
 * <ul>
 *   <li>토스가 처리한 결과: 승인·거절({@link ConfirmResult}, {@link CancelResult}), 조회 결과.</li>
 *   <li>결과를 모름: 토스가 응답하지 않거나(연결 실패, 시간 초과) 토스 쪽 오류(5xx)라 처리됐는지 모른다. {@link PaymentGatewayException}을 던진다.
 *       서비스는 502 PAYMENT_GATEWAY_ERROR로 끝내고 아무것도 저장하지 않는다(spec 6.7.1, 6.13).</li>
 *   <li>우리 쪽 설정 오류(키 문제)나 예상하지 못한 오류: 그 밖의 예외. 500 INTERNAL_ERROR다(결정 0571의 5번).</li>
 * </ul>
 *
 * <p>모든 POST는 토스 멱등 키를 붙인다. 같은 주문·결제를 다시 보내면 같은 키라 토스가 처음 결과를 주므로, 결과를 모를 때 다시 보내도 두 번 승인·취소되지 않는다(결정 0571의 4번).
 * 한 호출 안에서 토스를 자동으로 다시 부르지 않는다(결정 0571의 6번).
 */
public interface TossPayments {

    /** 결제 준비 응답의 {@code gateway}·{@code clientKey}(spec 6.7). 화면은 이 값으로 토스 결제창 또는 가짜 결제창을 연다. */
    Checkout checkout();

    /**
     * 결제 승인({@code POST /v1/payments/confirm}). 토스 응답이 승인(DONE)이고 주문 번호·금액이 요청과 같으면 {@link ConfirmResult#APPROVED}다.
     *
     * @throws PaymentGatewayException 결과를 모름
     */
    ConfirmResult confirm(ConfirmRequest request);

    /**
     * 결제 취소(전액, {@code POST /v1/payments/{paymentKey}/cancel}). 이미 취소된 결제도 {@link CancelResult#CANCELED}다(결정 0571의 5번).
     *
     * @throws PaymentGatewayException 결과를 모름
     */
    CancelResult cancel(CancelRequest request);

    /**
     * 주문 번호로 조회({@code GET /v1/payments/orders/{orderId}}). 토스에서 승인돼 있고(DONE) 취소되지 않은 결제면 그 결제, 아니면(승인 전, 만료, 취소됨, 없음) 빈 값이다.
     * 주문 정리(spec 6.7.4)와 승인의 '이미 처리된 결제' 응답 확인(결정 0571의 5번)에 쓴다.
     *
     * @throws PaymentGatewayException 결과를 모름
     */
    Optional<Approval> findApproval(String orderId);

    /** 결제창의 종류(spec 6.7 {@code gateway}). */
    enum Gateway {
        /** 토스 테스트 모드(운영·스테이징 서버). */
        TOSS,
        /** 가짜 토스의 가짜 결제창(그 밖의 서버). */
        FAKE
    }

    /**
     * @param clientKey 토스 결제창 SDK의 화면용 키(공개 값). {@link Gateway#FAKE}면 없다
     */
    record Checkout(Gateway gateway, @Nullable String clientKey) {

        public Checkout {
            Objects.requireNonNull(gateway);
            if ((gateway == Gateway.TOSS) == (clientKey == null)) {
                throw new IllegalArgumentException("화면용 키는 토스 결제창에만 있다");
            }
        }
    }

    /**
     * @param idempotencyKey 토스 멱등 키({@code confirm-{orderId}}, {@link Payment#confirmIdempotencyKey()})
     */
    record ConfirmRequest(String orderId, String paymentKey, long amount, String idempotencyKey) {

        public ConfirmRequest {
            Objects.requireNonNull(orderId);
            Objects.requireNonNull(paymentKey);
            Objects.requireNonNull(idempotencyKey);
        }
    }

    /**
     * 결제 취소 요청. 금액을 넣지 않아 전액 취소다(부분 취소 없음, spec 8장).
     *
     * @param reason 토스의 {@code cancelReason}(필수)
     * @param idempotencyKey 토스 멱등 키({@code cancel-{결제 id}}, {@link Payment#cancelIdempotencyKey()})
     */
    record CancelRequest(String paymentKey, String reason, String idempotencyKey) {

        public CancelRequest {
            Objects.requireNonNull(paymentKey);
            Objects.requireNonNull(reason);
            Objects.requireNonNull(idempotencyKey);
        }
    }

    /** 토스에서 승인돼 있는 결제(조회 결과). */
    record Approval(String paymentKey, long totalAmount) {

        public Approval {
            Objects.requireNonNull(paymentKey);
        }
    }

    enum ConfirmResult {
        /** 승인됨. */
        APPROVED,
        /** 토스가 승인을 거절함(카드 거절, 인증 만료 등). 402 PAYMENT_FAILED. */
        DECLINED
    }

    enum CancelResult {
        /** 취소됨(이미 취소된 결제 포함). */
        CANCELED,
        /** 토스가 취소를 거절함. 402 REFUND_FAILED. */
        DECLINED
    }
}
