package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.UnsupportedEncodingException;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/**
 * 결제 API(결제 준비 {@code POST /api/payments}, 결제 승인 {@code POST /api/payments/confirm}, spec 6.7)와 내 예매 API({@code GET /api/reservations}) 요청 도우미.
 * 인증은 {@link AuthRequests#asUser(long)}로 붙인다. 결제 준비부터 승인까지 한 번에 하는 것은 {@link IntegrationTest#prepareAndConfirm(long, long)}이다.
 *
 * <pre>{@code
 * Order order = prepareOrder(alice, holdId);                    // 결제 준비(201)
 * mockMvc.perform(confirm(order)).andExpect(status().isCreated()); // 토스 결제창에서 돌아온 값으로 승인
 * }</pre>
 */
public final class PaymentRequests {

    private PaymentRequests() {
    }

    /** 결제 준비가 만든 주문(결제 준비를 요청한 사용자, 주문 번호, 금액). */
    public record Order(long userId, String orderId, long amount) {
    }

    /** 사용자 userId의 결제 준비 요청. */
    public static MockHttpServletRequestBuilder prepare(long userId, long holdId) {
        return prepareWithBody(userId, prepareBody(holdId));
    }

    /** 본문을 그대로 보내는 결제 준비 요청(입력 검증 테스트용). */
    public static MockHttpServletRequestBuilder prepareWithBody(long userId, String body) {
        return post("/api/payments")
                .with(AuthRequests.asUser(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    /** 결제 준비 응답(201)의 주문. */
    public static Order order(long userId, MvcResult prepared) {
        String body = content(prepared);
        Number amount = JsonPath.read(body, "$.amount");
        return new Order(userId, JsonPath.read(body, "$.orderId"), amount.longValue());
    }

    /**
     * 주문을 결제창에서 승인하고 돌아온 값으로 보내는 결제 승인 요청. 결제 키는 그 주문에서 정한 값이라({@link #paymentKey}) 같은 주문을 다시 보내면 같은 요청이다.
     * 금액은 결제 준비 응답의 금액이다.
     */
    public static MockHttpServletRequestBuilder confirm(Order order) {
        return confirm(order.userId(), order.orderId(), paymentKey(order.orderId()), order.amount());
    }

    /** 사용자 userId의 결제 승인 요청(값을 정함). */
    public static MockHttpServletRequestBuilder confirm(long userId, String orderId, String paymentKey, long amount) {
        return confirmWithBody(userId, confirmBody(orderId, paymentKey, amount));
    }

    /** 본문을 그대로 보내는 결제 승인 요청(입력 검증 테스트용). */
    public static MockHttpServletRequestBuilder confirmWithBody(long userId, String body) {
        return post("/api/payments/confirm")
                .with(AuthRequests.asUser(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    /** 가짜 결제창의 '승인'이 붙이는 것과 같은 꼴의 결제 키(spec 7.3: {@code fake_<…>}). 가짜 토스는 결제 키를 검사하지 않는다. */
    public static String paymentKey(String orderId) {
        return "fake_" + orderId;
    }

    /** 사용자 userId의 내 예매 요청(spec 6.8). */
    public static MockHttpServletRequestBuilder reservations(long userId) {
        return get("/api/reservations").with(AuthRequests.asUser(userId));
    }

    /** spec 6.7 결제 준비 요청 본문: {@code {"holdId": 31}}. */
    public static String prepareBody(long holdId) {
        return "{\"holdId\":" + holdId + "}";
    }

    /** spec 6.7 결제 승인 요청 본문. 문자열 값은 JSON 문자열로 그대로 넣는다(테스트 값에 따옴표·역슬래시는 쓰지 않는다). */
    public static String confirmBody(String orderId, String paymentKey, long amount) {
        return "{\"orderId\":\"" + orderId + "\",\"paymentKey\":\"" + paymentKey + "\",\"amount\":" + amount + "}";
    }

    /** 결제 승인 응답(201)의 예매 id. */
    public static long reservationId(MvcResult result) {
        Number value = JsonPath.read(content(result), "$.reservation.id");
        return value.longValue();
    }

    /** 결제 승인 응답(201)의 결제 id. */
    public static long paymentId(MvcResult result) {
        Number value = JsonPath.read(content(result), "$.paymentId");
        return value.longValue();
    }

    private static String content(MvcResult result) {
        try {
            return result.getResponse().getContentAsString();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
