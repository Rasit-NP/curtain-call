package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 예매 상세({@code GET /api/reservations/{reservationId}}, spec 6.14), 예매 취소({@code POST /api/reservations/{reservationId}/cancel}, spec 6.13),
 * 예매 선물({@code POST /api/reservations/{reservationId}/gift}, spec 6.15) 요청 도우미. 인증은 {@link AuthRequests#asUser(long)}로 붙인다.
 * 내 예매 목록은 {@link PaymentRequests#reservations(long)}다.
 */
public final class ReservationRequests {

    private ReservationRequests() {
    }

    /** 사용자 userId의 예매 상세 요청. */
    public static MockHttpServletRequestBuilder detail(long userId, long reservationId) {
        return get("/api/reservations/{reservationId}", reservationId).with(AuthRequests.asUser(userId));
    }

    /** 사용자 userId의 예매 취소 요청. 요청 본문과 Idempotency-Key는 없다(spec 6.13, 지금 화면). */
    public static MockHttpServletRequestBuilder cancel(long userId, long reservationId) {
        return post("/api/reservations/{reservationId}/cancel", reservationId).with(AuthRequests.asUser(userId));
    }

    /** 확인 창의 좌석을 담은 예매 취소 요청: {@code {"seatIds": [...]}}(spec 6.13). */
    public static MockHttpServletRequestBuilder cancelSeats(long userId, long reservationId, long... seatIds) {
        return cancelWithBody(userId, reservationId, "{\"seatIds\":" + jsonArray(seatIds) + "}");
    }

    /** 본문을 그대로 보내는 예매 취소 요청(입력 검증 테스트용). */
    public static MockHttpServletRequestBuilder cancelWithBody(long userId, long reservationId, String body) {
        return cancel(userId, reservationId).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    /** 좌석을 골라 보내는 예매 선물 요청: {@code {"recipientNickname": "...", "seatIds": [...]}}(spec 6.15). */
    public static MockHttpServletRequestBuilder giftSeats(long userId, long reservationId, String recipientNickname, long... seatIds) {
        return giftWithBody(userId, reservationId,
                "{\"recipientNickname\":\"" + recipientNickname + "\",\"seatIds\":" + jsonArray(seatIds) + "}");
    }

    private static String jsonArray(long... values) {
        return java.util.Arrays.stream(values).mapToObj(Long::toString).collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    /** 사용자 userId의 예매 선물 요청. 본문은 {@code {"recipientNickname": "..."}}이고 Idempotency-Key는 없다(spec 6.15). */
    public static MockHttpServletRequestBuilder gift(long userId, long reservationId, String recipientNickname) {
        return giftWithBody(userId, reservationId, giftBody(recipientNickname));
    }

    /** 본문을 그대로 보내는 예매 선물 요청(입력 검증 테스트용). */
    public static MockHttpServletRequestBuilder giftWithBody(long userId, long reservationId, String body) {
        return post("/api/reservations/{reservationId}/gift", reservationId)
                .with(AuthRequests.asUser(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    /** spec 6.15 요청 본문. 닉네임은 JSON 문자열로 그대로 넣는다(테스트 값에 따옴표·역슬래시는 쓰지 않는다). */
    public static String giftBody(String recipientNickname) {
        return "{\"recipientNickname\":\"" + recipientNickname + "\"}";
    }
}
