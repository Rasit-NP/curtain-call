package com.curtaincall.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import java.io.UnsupportedEncodingException;
import java.util.function.BiConsumer;
import java.util.stream.Collectors;
import java.util.stream.LongStream;

import org.jspecify.annotations.Nullable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.jayway.jsonpath.JsonPath;

/**
 * 선점 API(생성 {@code POST /api/holds}, 조회 {@code GET}·해제 {@code DELETE /api/holds/{holdId}}) 요청 도우미.
 * 인증은 {@link AuthRequests#asUser(long)}로 붙인다. {@link #hold}는 보내기 직전에 그 사용자를 입장시킨다(R13).
 *
 * <pre>{@code
 * long holdId = HoldRequests.holdId(mockMvc.perform(HoldRequests.hold(userId, performanceId, seatA, seatB))
 *         .andExpect(status().isCreated()).andReturn());
 * }</pre>
 */
public final class HoldRequests {

    /** 선점 직전에 사용자를 입장시키는 방법(사용자 id, 공연 id). 통합 테스트 기반이 테스트마다 정한다({@link IntegrationTest}). */
    private static volatile @Nullable BiConsumer<Long, Long> admission;

    private HoldRequests() {
    }

    static void useAdmission(LongBiConsumer admit) {
        admission = (userId, performanceId) -> admit.accept(performanceId, userId);
    }

    /**
     * 사용자 userId로 공연의 좌석 묶음을 선점하는 요청. 보내기 직전(perform 때)에 그 사용자를 그 공연에 그 시각으로 입장시킨다(R13, {@link TestQueues#admit}).
     * 선점이 목적인 R1~R11 테스트가 입장과 상관없이 선점하게 한다. 입장을 보는 테스트는 {@link #holdWithoutAdmission}을 쓴다.
     */
    public static MockHttpServletRequestBuilder hold(long userId, long performanceId, long... seatIds) {
        return holdWithoutAdmission(userId, performanceId, seatIds).with(request -> {
            BiConsumer<Long, Long> admit = admission;
            if (admit == null) {
                throw new IllegalStateException("입장시키는 방법이 없다(IntegrationTest를 상속하지 않은 테스트)");
            }
            admit.accept(userId, performanceId);
            return request;
        });
    }

    /** 사용자 userId로 공연의 좌석 묶음을 선점하는 요청. 입장시키지 않는다(대기열 R13 테스트). */
    public static MockHttpServletRequestBuilder holdWithoutAdmission(long userId, long performanceId, long... seatIds) {
        return post("/api/holds")
                .with(AuthRequests.asUser(userId))
                .contentType(MediaType.APPLICATION_JSON)
                .content(body(performanceId, seatIds));
    }

    /** (공연 id, 사용자 id)를 받는 입장 방법. */
    @FunctionalInterface
    interface LongBiConsumer {
        void accept(long performanceId, long userId);
    }

    /** 사용자 userId로 선점을 조회하는 요청(spec 6.5). */
    public static MockHttpServletRequestBuilder getHold(long userId, long holdId) {
        return get("/api/holds/{holdId}", holdId).with(AuthRequests.asUser(userId));
    }

    /** 사용자 userId로 선점을 해제하는 요청(spec 6.6). */
    public static MockHttpServletRequestBuilder release(long userId, long holdId) {
        return delete("/api/holds/{holdId}", holdId).with(AuthRequests.asUser(userId));
    }

    /** spec 6.4 요청 본문: {@code {"performanceId": 1, "seatIds": [101, 104]}}. */
    public static String body(long performanceId, long... seatIds) {
        String ids = LongStream.of(seatIds).mapToObj(Long::toString).collect(Collectors.joining(",", "[", "]"));
        return "{\"performanceId\":" + performanceId + ",\"seatIds\":" + ids + "}";
    }

    /** 선점 응답(201 Hold)의 id. */
    public static long holdId(MvcResult result) {
        try {
            Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
            return id.longValue();
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** 오류 응답의 code. */
    public static String code(MvcResult result) {
        try {
            return JsonPath.read(result.getResponse().getContentAsString(), "$.code");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }
}
