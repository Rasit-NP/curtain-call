package com.curtaincall.payment.application;

import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.reservation.application.ReservationDetail;

/**
 * 처리한 결제 승인의 결과(spec 6.7 오류 표 4~6번, 8번과 승인). 결제 서비스는 이 결과를 돌려주고 트랜잭션을 커밋한다. 그래서 거절(402)이어도 결제 FAILED가
 * 남는다. 금액 불일치(400), 결과 모름(502), 예상하지 못한 오류(500)는 예외로 끝나 되돌려진다.
 *
 * <p>이 결과(201, 402, 404, 409)는 응답으로 바뀌어 같은 트랜잭션에서 그 주문의 결제 행에 저장된다(R5, spec 6.7.1, {@link PaymentService#confirm}).
 */
public sealed interface PaymentOutcome {

    /** 승인(201): 결제 id, 결제 금액, 만든 예매. */
    record Approved(long paymentId, long amount, ReservationDetail reservation) implements PaymentOutcome {
    }

    /**
     * 거부(404 NOT_FOUND, 409 PERFORMANCE_STARTED, 409 HOLD_EXPIRED)나 토스 거절(402 PAYMENT_FAILED). 거부는 아무것도 바꾸지 않았고(결제는 READY),
     * 거절은 결제 FAILED만 남겼다.
     */
    record Rejected(ErrorCode code, String detail) implements PaymentOutcome {

        static Rejected of(ErrorCode code) {
            return new Rejected(code, code.defaultDetail());
        }
    }
}
