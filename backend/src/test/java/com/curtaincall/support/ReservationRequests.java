package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 예매 상세({@code GET /api/reservations/{reservationId}}, spec 6.14)와 예매 취소({@code POST /api/reservations/{reservationId}/cancel}, spec 6.13)
 * 요청 도우미. 인증은 {@link AuthRequests#asUser(long)}로 붙인다. 내 예매 목록은 {@link PaymentRequests#reservations(long)}다.
 */
public final class ReservationRequests {

    private ReservationRequests() {
    }

    /** 사용자 userId의 예매 상세 요청. */
    public static MockHttpServletRequestBuilder detail(long userId, long reservationId) {
        return get("/api/reservations/{reservationId}", reservationId).with(AuthRequests.asUser(userId));
    }

    /** 사용자 userId의 예매 취소 요청. 요청 본문과 Idempotency-Key는 없다(spec 6.13). */
    public static MockHttpServletRequestBuilder cancel(long userId, long reservationId) {
        return post("/api/reservations/{reservationId}/cancel", reservationId).with(AuthRequests.asUser(userId));
    }
}
