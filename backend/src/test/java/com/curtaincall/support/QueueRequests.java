package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.UnsupportedEncodingException;

import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/** 대기열 API(spec 6.17) 요청 도우미: 줄 서기 {@code POST}, 순서 확인 {@code GET}, 나가기·반납 {@code DELETE /api/performances/{id}/queue}. */
public final class QueueRequests {

    private static final String PATH = "/api/performances/{performanceId}/queue";

    private QueueRequests() {
    }

    public static MockHttpServletRequestBuilder enter(long userId, long performanceId) {
        return post(PATH, performanceId).with(AuthRequests.asUser(userId));
    }

    public static MockHttpServletRequestBuilder check(long userId, long performanceId) {
        return get(PATH, performanceId).with(AuthRequests.asUser(userId));
    }

    public static MockHttpServletRequestBuilder leave(long userId, long performanceId) {
        return delete(PATH, performanceId).with(AuthRequests.asUser(userId));
    }

    /** 응답(200 QueueStatus)을 'ADMITTED 0'·'WAITING 3'처럼 한 줄로. */
    public static String status(MvcResult result) {
        try {
            String body = result.getResponse().getContentAsString();
            String status = JsonPath.read(body, "$.status");
            Number ahead = JsonPath.read(body, "$.ahead");
            return status + " " + ahead.longValue();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
