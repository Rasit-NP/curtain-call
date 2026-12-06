package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * 직원 API 요청 도우미(spec 6.18): 입장 처리할 회차 {@code GET /api/staff/performances}, 입장 처리 {@code POST /api/staff/performances/{id}/check-ins}.
 * 인증은 {@link AuthRequests#asUser(long)}로 붙인다. 직원은 {@link TestStaff}로 만든다.
 */
public final class CheckInRequests {

    private CheckInRequests() {
    }

    /** 사용자 userId의 입장 처리할 회차 목록 요청. */
    public static MockHttpServletRequestBuilder performances(long userId) {
        return get("/api/staff/performances").with(AuthRequests.asUser(userId));
    }

    /** 사용자 userId가 회차 performanceId에서 입장 코드로 입장 처리하는 요청: {@code {"entryCode": "..."}}. */
    public static MockHttpServletRequestBuilder byEntryCode(long userId, long performanceId, String entryCode) {
        return withBody(userId, performanceId, "{\"entryCode\":\"" + entryCode + "\"}");
    }

    /** 사용자 userId가 회차 performanceId에서 예매번호로 입장 처리하는 요청: {@code {"reservationNumber": "..."}}. */
    public static MockHttpServletRequestBuilder byReservationNumber(long userId, long performanceId, String reservationNumber) {
        return withBody(userId, performanceId, "{\"reservationNumber\":\"" + reservationNumber + "\"}");
    }

    /** 본문을 그대로 보내는 입장 처리 요청(입력 검증 테스트용). */
    public static MockHttpServletRequestBuilder withBody(long userId, long performanceId, String body) {
        return anonymous(performanceId, body).with(AuthRequests.asUser(userId));
    }

    /** 토큰 없는 입장 처리 요청. */
    public static MockHttpServletRequestBuilder anonymous(long performanceId, String body) {
        return post("/api/staff/performances/{performanceId}/check-ins", performanceId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }
}
