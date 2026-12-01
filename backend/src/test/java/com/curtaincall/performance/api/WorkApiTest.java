package com.curtaincall.performance.api;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestTokens;

/**
 * 작품별 공연 목록 {@code GET /api/works}(spec 6.12, Issue #96)와 공개 경로(R6), 시작한 회차 빼기(R7).
 *
 * <ul>
 *   <li>{@code WorkSummary { id, title, posterUrl, performances: WorkPerformance[] }}, {@code WorkPerformance { id, startsAt, venue, price }}.</li>
 *   <li>{@code performances}는 시작하지 않은 회차(현재 시각 &lt; startsAt)만 startsAt 오름차순, 같으면 id 오름차순이다.</li>
 *   <li>작품은 첫 회차의 startsAt 오름차순, 같으면 작품 id 오름차순이다. 시작하지 않은 회차가 없는 작품은 넣지 않는다. 없으면 [].</li>
 * </ul>
 *
 * <p>테스트 데이터는 테스트마다 직접 만든다(시드에 기대지 않는다). 시각은 테스트 시계로 옮긴다(기본 2026-12-01T10:00:00Z).
 */
class WorkApiTest extends IntegrationTest {

    private static final String WORKS = "/api/works";
    /** 시계의 기본 시각보다 뒤다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Duration HOUR = Duration.ofHours(1);
    private static final Duration DAY = Duration.ofDays(1);

    @Autowired
    private TestPerformances performances;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Test
    @DisplayName("R6: 작품별 공연 목록은 토큰 없이 200이다")
    void listIsPublic() throws Exception {
        long venue = performances.createVenue("공개홀");
        long work = performances.createWork("공개 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(work))))
                .andExpect(jsonPath("$[0].performances[*].id", contains(asInt(performance))));
    }

    @Test
    @DisplayName("WorkSummary는 id·title·posterUrl·performances이고, WorkPerformance는 id·startsAt·venue(공연장 이름)·price·remainingSeats·totalSeats다")
    void shape() throws Exception {
        long venue = performances.createVenue("대학로 시험홀");
        long work = performances.createWork("작은 방의 햄릿", "/posters/small-room-hamlet.svg");
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        performances.addSeat(performance, "A", 1, 1, 1);
        performances.addSeat(performance, "A", 2, 1, 2, "SOLD");

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].*", hasSize(4)))
                .andExpect(jsonPath("$[0].id").value(work))
                .andExpect(jsonPath("$[0].title").value("작은 방의 햄릿"))
                .andExpect(jsonPath("$[0].posterUrl").value("/posters/small-room-hamlet.svg"))
                .andExpect(jsonPath("$[0].performances", hasSize(1)))
                .andExpect(jsonPath("$[0].performances[0].*", hasSize(6)))
                .andExpect(jsonPath("$[0].performances[0].id").value(performance))
                .andExpect(jsonPath("$[0].performances[0].startsAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$[0].performances[0].venue").value("대학로 시험홀"))
                .andExpect(jsonPath("$[0].performances[0].price").value(30000))
                .andExpect(jsonPath("$[0].performances[0].remainingSeats").value(1))
                .andExpect(jsonPath("$[0].performances[0].totalSeats").value(2));
    }

    @Test
    @DisplayName("포스터가 없는 작품은 posterUrl이 null이다(항목은 빠지지 않는다)")
    void missingPosterIsNull() throws Exception {
        long venue = performances.createVenue("포스터 없는 홀");
        long work = performances.createWork("포스터 없는 작품", null);
        performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0]", hasKey("posterUrl")))
                .andExpect(jsonPath("$[0].posterUrl", nullValue()));
    }

    @Test
    @DisplayName("한 작품의 회차는 공연장·가격이 달라도 한 작품에 모이고, 회차마다 그 공연장과 가격을 준다")
    void performancesOfOneWorkAreGrouped() throws Exception {
        long hall = performances.createVenue("커튼홀");
        long attic = performances.createVenue("다락극장");
        long work = performances.createWork("순회 작품", null);
        long atHall = performances.createPerformanceOfWork(work, hall, STARTS_AT, 30000);
        long atAttic = performances.createPerformanceOfWork(work, attic, STARTS_AT.plus(DAY), 25000);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].performances[*].id", contains(asInt(atHall), asInt(atAttic))))
                .andExpect(jsonPath("$[0].performances[*].venue", contains("커튼홀", "다락극장")))
                .andExpect(jsonPath("$[0].performances[*].price", contains(30000, 25000)));
    }

    @Test
    @DisplayName("작품의 회차는 시작 시각 오름차순이고, 시작 시각이 같으면 id 오름차순이다")
    void performancesAreOrderedByStartsAtThenId() throws Exception {
        long hall = performances.createVenue("정렬홀");
        long annex = performances.createVenue("정렬홀 2관");
        long work = performances.createWork("정렬 작품", null);
        long latest = performances.createPerformanceOfWork(work, hall, STARTS_AT.plus(DAY), 30000);
        long sameFirst = performances.createPerformanceOfWork(work, hall, STARTS_AT, 30000);
        long earliest = performances.createPerformanceOfWork(work, annex, STARTS_AT.minusSeconds(1), 30000);
        long sameSecond = performances.createPerformanceOfWork(work, annex, STARTS_AT, 30000);
        // id가 작은 쪽을 나중에 다시 써 저장 순서를 id 순서와 다르게 둔다. id 정렬이 빠지면 저장 순서대로 나와 실패한다.
        performances.rewritePerformance(sameFirst);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].performances[*].id", contains(
                        asInt(earliest), asInt(sameFirst), asInt(sameSecond), asInt(latest))));
    }

    /**
     * 작품 순서는 만든 순서나 첫 번째로 넣은 회차가 아니라 가장 이른 회차(첫 회차)의 시작 시각이다. 첫 회차의 시작 시각이 같으면 작품 id 오름차순이다:
     * 회차 id가 작은 쪽(먼저 넣은 회차)이 아니다.
     */
    @Test
    @DisplayName("작품은 첫 회차의 시작 시각 오름차순이고, 같으면 작품 id 오름차순이다(회차 id 순서가 아니다)")
    void worksAreOrderedByFirstPerformanceThenWorkId() throws Exception {
        long hall = performances.createVenue("순서홀");
        long annex = performances.createVenue("순서홀 2관");
        long late = performances.createWork("늦게 시작하는 작품", null);
        long earlyLater = performances.createWork("나중 회차를 먼저 넣은 작품", null);
        long tieLowId = performances.createWork("같은 시각, 작품 id가 작은 작품", null);
        long tieHighId = performances.createWork("같은 시각, 작품 id가 큰 작품", null);
        performances.createPerformanceOfWork(late, hall, STARTS_AT.plus(HOUR.multipliedBy(2)), 30000);
        // 먼저 넣은 회차는 늦지만, 나중에 넣은 회차가 가장 이르다.
        performances.createPerformanceOfWork(earlyLater, hall, STARTS_AT.plus(HOUR.multipliedBy(3)), 30000);
        performances.createPerformanceOfWork(earlyLater, annex, STARTS_AT.minus(HOUR), 30000);
        // 같은 시각: 작품 id가 큰 작품의 회차를 먼저 넣어 회차 id가 더 작게 한다.
        performances.createPerformanceOfWork(tieHighId, hall, STARTS_AT, 30000);
        performances.createPerformanceOfWork(tieLowId, annex, STARTS_AT, 30000);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(earlyLater), asInt(tieLowId), asInt(tieHighId), asInt(late))));
    }

    @Test
    @DisplayName("회차가 없으면 빈 목록이다")
    void emptyList() throws Exception {
        performances.createWork("회차 없는 작품", null);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("R7: 시작 1초 전인 회차는 나오고, 시작 시각이 된 회차는 빠진다(같은 작품의 다른 회차는 남는다)")
    void startedPerformanceIsExcluded() throws Exception {
        long venue = performances.createVenue("경계홀");
        long work = performances.createWork("경계 작품", null);
        long first = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        long next = performances.createPerformanceOfWork(work, venue, STARTS_AT.plus(DAY), 30000);

        clock.setInstant(STARTS_AT.minusSeconds(1));
        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].performances[*].id", contains(asInt(first), asInt(next))));

        clock.setInstant(STARTS_AT);
        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(work))))
                .andExpect(jsonPath("$[0].performances[*].id", contains(asInt(next))));
    }

    @Test
    @DisplayName("R7: 모든 회차가 시작한 작품은 빠지고, 시작하지 않은 회차가 있는 작품만 남는다. 작품 순서는 남은 회차로 정한다")
    void workWithOnlyStartedPerformancesIsExcluded() throws Exception {
        long venue = performances.createVenue("지난홀");
        long annex = performances.createVenue("지난홀 2관");
        long finished = performances.createWork("끝난 작품", null);
        long running = performances.createWork("공연 중인 작품", null);
        long upcoming = performances.createWork("곧 시작하는 작품", null);
        performances.createPerformanceOfWork(finished, venue, STARTS_AT.minus(DAY), 30000);
        performances.createPerformanceOfWork(finished, venue, STARTS_AT, 30000);
        // 공연 중인 작품은 지난 회차가 가장 이르지만, 남은 회차(STARTS_AT + 2시간)로 순서를 정한다.
        performances.createPerformanceOfWork(running, annex, STARTS_AT.minus(DAY.multipliedBy(2)), 30000);
        long runningNext = performances.createPerformanceOfWork(running, annex, STARTS_AT.plus(HOUR.multipliedBy(2)), 30000);
        long upcomingFirst = performances.createPerformanceOfWork(upcoming, venue, STARTS_AT.plus(HOUR), 30000);

        clock.setInstant(STARTS_AT);
        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(upcoming), asInt(running))))
                .andExpect(jsonPath("$[0].performances[*].id", contains(asInt(upcomingFirst))))
                .andExpect(jsonPath("$[1].performances[*].id", contains(asInt(runningNext))));
    }

    @Test
    @DisplayName("R7: 모든 회차가 시작했으면 빈 목록이다")
    void allStartedIsEmpty() throws Exception {
        long venue = performances.createVenue("끝난홀");
        long work = performances.createWork("끝난 작품", null);
        performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);

        clock.setInstant(STARTS_AT);
        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("R6: GET /api/works만 공개다. 다른 메서드와 그 아래 경로(GET /api/works/1)는 토큰 없이 401 AUTH_REQUIRED다")
    void onlyGetListIsPublic() throws Exception {
        expectAuthRequired(mockMvc.perform(post(WORKS)));
        expectAuthRequired(mockMvc.perform(put(WORKS)));
        expectAuthRequired(mockMvc.perform(patch(WORKS)));
        expectAuthRequired(mockMvc.perform(delete(WORKS)));
        expectAuthRequired(mockMvc.perform(get(WORKS + "/1")));
    }

    @Test
    @DisplayName("R6: 공개 API라도 잘못되거나 만료된 토큰을 붙이면 401 AUTH_REQUIRED다(spec 3.1)")
    void badTokenOnPublicListIsAuthRequired() throws Exception {
        String expired = TestTokens.sign(jwtEncoder, 42L, clock.instant().minus(HOUR.multipliedBy(2)), clock.instant().minus(HOUR));
        String wrongKey = TestTokens.signWithOtherKey(42L, clock.instant(), clock.instant().plus(HOUR));

        for (String bad : new String[] {expired, wrongKey, "not-a-jwt"}) {
            expectAuthRequired(mockMvc.perform(get(WORKS).header(HttpHeaders.AUTHORIZATION, "Bearer " + bad)));
        }
    }

    private static void expectAuthRequired(ResultActions result) throws Exception {
        result.andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("AUTH_REQUIRED"))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, startsWith("Bearer")));
    }

    /** JsonPath는 작은 정수를 Integer로 읽는다. 테스트 데이터의 id는 작으므로 int로 바꿔 비교한다. */
    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
