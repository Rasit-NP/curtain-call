package com.curtaincall.queue;

import static com.curtaincall.support.QueueRequests.check;
import static com.curtaincall.support.QueueRequests.enter;
import static com.curtaincall.support.QueueRequests.leave;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.curtaincall.queue.infra.QueueKeys;
import com.curtaincall.support.AuthRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.QueueRequests;
import com.curtaincall.support.TestPerformances;

/**
 * 대기열 API(spec 6.17)와 R12(줄과 입장 인원)의 판정(2.6): 입장 끝남 → 2분 무응답 → 채우기. 판정은 Redis의 Lua 스크립트 안에 있어
 * Testcontainers Redis로 본다. 시각은 주입한 시계를 옮겨 스크립트에 넘긴다(결정 0611의 3번). 동시에 오는 요청은 {@code QueueConcurrencyTest}가 다룬다.
 *
 * <p>입장 인원은 작품마다 테스트가 정한다(시드 값에 기대지 않는다). 경계는 무응답 2분(1분 59.999초와 2분), 입장 5분(4분 59.999초와 5분),
 * 입장 인원(인원 − 1명과 인원만큼 입장해 있을 때)이다.
 */
class QueueApiTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** 명세 값을 그대로 쓴다(구현의 상수를 쓰지 않는다). */
    private static final Duration ADMISSION = Duration.ofMinutes(5);
    private static final Duration IDLE = Duration.ofMinutes(2);
    private static final Duration ONE_MS = Duration.ofMillis(1);

    @Autowired
    private TestPerformances performances;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long venue;
    /** 입장 인원이 2인 작품의 공연. */
    private long popular;
    private long work;
    private long a;
    private long b;
    private long c;
    private long d;

    @BeforeEach
    void createPerformanceAndUsers() {
        venue = performances.createVenue("대기열관");
        work = performances.createWork("인기 작품", null, 2);
        popular = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        a = testUsers.create("queue-a", "password-a");
        b = testUsers.create("queue-b", "password-b");
        c = testUsers.create("queue-c", "password-c");
        d = testUsers.create("queue-d", "password-d");
    }

    @Test
    @DisplayName("R12: 줄이 없으면 줄 서기가 바로 ADMITTED(ahead 0)를 준다")
    void enterWithoutLineIsAdmittedAtOnce() throws Exception {
        mockMvc.perform(enter(a, popular))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ADMITTED"))
                .andExpect(jsonPath("$.ahead").value(0));
    }

    @Test
    @DisplayName("R12: 입장 인원이 2인 공연에 A·B·C·D가 차례로 줄 서면 A·B는 ADMITTED, C는 WAITING(ahead 0), D는 WAITING(ahead 1)이다")
    void firstComeFirstAdmittedUpToCapacity() throws Exception {
        assertThat(queueOf(enter(a, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(enter(b, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(enter(c, popular))).isEqualTo("WAITING 0");
        assertThat(queueOf(enter(d, popular))).isEqualTo("WAITING 1");

        assertThat(queueOf(check(a, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");
        assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 1");
    }

    @Test
    @DisplayName("R12: 응답은 status와 ahead뿐이다(입장 인원·순번·입장 만료 시각 없음, spec 5장)")
    void responseHasOnlyStatusAndAhead() throws Exception {
        assertThat(body(enter(a, popular))).isEqualTo("{\"status\":\"ADMITTED\",\"ahead\":0}");
        assertThat(body(enter(b, popular))).isEqualTo("{\"status\":\"ADMITTED\",\"ahead\":0}");
        assertThat(body(enter(c, popular))).isEqualTo("{\"status\":\"WAITING\",\"ahead\":0}");
        assertThat(body(check(c, popular))).isEqualTo("{\"status\":\"WAITING\",\"ahead\":0}");
        assertThat(body(check(a, popular))).isEqualTo("{\"status\":\"ADMITTED\",\"ahead\":0}");
    }

    @Test
    @DisplayName("R12: 입장한 A가 나가면(DELETE) C가 입장하고, 기다리는 C가 나가면 D의 ahead가 줄어든다")
    void leavingAdmitsNextAndShortensLine() throws Exception {
        lineUp(a, b, c, d);
        long e = testUsers.create("queue-e", "password-e");
        assertThat(queueOf(enter(e, popular))).isEqualTo("WAITING 2");

        mockMvc.perform(leave(a, popular)).andExpect(status().isNoContent());
        assertThat(queueOf(check(c, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 0");
        assertThat(queueOf(check(e, popular))).isEqualTo("WAITING 1");

        mockMvc.perform(leave(d, popular)).andExpect(status().isNoContent());
        assertThat(queueOf(check(e, popular))).isEqualTo("WAITING 0");
        expectNotInLine(a);
        expectNotInLine(d);
    }

    @Test
    @DisplayName("R12: 같은 사용자가 줄 서기를 다시 보내면(새로고침) 순번이 그대로라 ahead가 같고, 입장해 있으면 그대로 ADMITTED다")
    void enteringAgainKeepsPlace() throws Exception {
        lineUp(a, b, c, d);

        assertThat(queueOf(enter(d, popular))).isEqualTo("WAITING 1");
        assertThat(queueOf(enter(c, popular))).isEqualTo("WAITING 0");
        assertThat(queueOf(enter(a, popular))).isEqualTo("ADMITTED 0");
        assertThat(testQueues.waiting(popular)).containsExactly(Long.toString(c), Long.toString(d));
        assertThat(testQueues.admitted(popular)).containsExactlyInAnyOrder(Long.toString(a), Long.toString(b));
    }

    @Test
    @DisplayName("R12: 마지막 확인 뒤 1분 59.999초의 순서 확인은 자리가 그대로이고, 2분이 된 순간에는 줄에서 빠져 404 NOT_FOUND다(뒤 사람의 ahead가 줄어든다)")
    void idleForTwoMinutesLeavesTheLine() throws Exception {
        lineUp(a, b, c);
        clock.advance(Duration.ofSeconds(1));
        assertThat(queueOf(enter(d, popular))).isEqualTo("WAITING 1");

        // C의 마지막 확인은 줄 선 때(0초), D는 1초. C가 확인하면 C의 확인 시각이 바뀐다.
        clock.advance(IDLE.minus(Duration.ofSeconds(1)).minus(ONE_MS));
        assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");

        // D의 마지막 확인(1초) + 2분이 된 순간: D는 빠지고, C는 그대로다.
        clock.advance(ONE_MS.plus(Duration.ofSeconds(1)));
        expectNotInLine(d);
        assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");
        assertThat(testQueues.waiting(popular)).containsExactly(Long.toString(c));
    }

    @Test
    @DisplayName("R12: 2분 무응답으로 빠지면 뒤에 기다리던 사람의 ahead가 줄어든다(빠진 사람의 확인 없이 다른 사람의 확인 때 정리)")
    void idleUserAheadIsRemovedOnOthersCheck() throws Exception {
        lineUp(a, b, c);
        clock.advance(Duration.ofMinutes(1));
        assertThat(queueOf(enter(d, popular))).isEqualTo("WAITING 1");

        clock.advance(Duration.ofMinutes(1));
        assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 0");
        expectNotInLine(c);
    }

    @Test
    @DisplayName("R12: 입장해 있는 사람은 순서를 확인하지 않아도 2분 무응답으로 빠지지 않고, 입장 만료 시각에 끝난다")
    void admittedUserIsNotRemovedForIdleness() throws Exception {
        lineUp(a);
        clock.advance(ADMISSION.minus(ONE_MS));
        assertThat(queueOf(check(a, popular))).isEqualTo("ADMITTED 0");
        clock.advance(ONE_MS);
        expectNotInLine(a);
    }

    @Test
    @DisplayName("R12: 입장 인원 − 1명이 입장해 있으면 다음 사람이 입장하고, 입장 인원만큼 입장해 있으면 기다린다")
    void capacityBoundary() throws Exception {
        long three = performances.createWork("입장 인원 3", null, 3);
        long performance = performances.createPerformanceOfWork(three, venue, STARTS_AT.plus(Duration.ofDays(1)), 30000);

        assertThat(queueOf(enter(a, performance))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(enter(b, performance))).isEqualTo("ADMITTED 0");
        // 3 − 1 = 2명이 입장해 있다: 다음 사람은 입장한다.
        assertThat(queueOf(enter(c, performance))).isEqualTo("ADMITTED 0");
        // 3명이 입장해 있다: 기다린다.
        assertThat(queueOf(enter(d, performance))).isEqualTo("WAITING 0");
        assertThat(testQueues.admitted(performance)).hasSize(3);
    }

    @Test
    @DisplayName("R12: 입장이 끝나면(입장 만료 시각) 그 자리로 기다리는 맨 앞 사람이 입장한다(그 공연의 다음 동작 때)")
    void endedAdmissionIsFilledOnNextOperation() throws Exception {
        Instant start = clock.instant();
        lineUp(a, b);
        clock.advance(Duration.ofMinutes(1));
        lineUp(c, d);

        // C·D는 2분 안에 한 번씩 순서를 확인한다(무응답으로 빠지지 않게). A·B의 입장 만료 1ms 전까지 C·D는 기다린다.
        for (Instant at : List.of(start.plusSeconds(150), start.plusSeconds(240), start.plus(ADMISSION).minus(ONE_MS))) {
            clock.setInstant(at);
            assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");
            assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 1");
        }

        // 만료 시각과 같은 순간: A·B의 입장이 끝나고 C·D가 입장한다.
        clock.advance(ONE_MS);
        assertThat(queueOf(check(d, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(check(c, popular))).isEqualTo("ADMITTED 0");
        expectNotInLine(a);
        expectNotInLine(b);
    }

    @Test
    @DisplayName("R12: 채우기로 입장한 사람의 입장 5분은 입장시킨 순간부터 센다(줄 선 때가 아니다)")
    void admissionCountsFromFillTime() throws Exception {
        lineUp(a, b, c);
        clock.advance(Duration.ofMinutes(1));
        mockMvc.perform(leave(a, popular)).andExpect(status().isNoContent());
        assertThat(queueOf(check(c, popular))).isEqualTo("ADMITTED 0");

        // C는 1분에 입장했다. 6분 − 1ms까지 입장해 있고 6분에 끝난다.
        clock.advance(ADMISSION.minus(ONE_MS));
        assertThat(queueOf(check(c, popular))).isEqualTo("ADMITTED 0");
        clock.advance(ONE_MS);
        expectNotInLine(c);
    }

    @Test
    @DisplayName("R12: 무응답으로 빠졌거나 입장이 끝난 사용자가 다시 줄 서면 맨 뒤에 선다(이전 순번을 쓰지 않는다)")
    void reenteringGoesToTheBack() throws Exception {
        lineUp(a, b, c);
        clock.advance(Duration.ofSeconds(30));
        lineUp(d);

        // 2분: C는 무응답으로 빠지고(D는 30초에 섰다), 다시 서면 D 뒤다.
        clock.advance(IDLE.minus(Duration.ofSeconds(30)));
        assertThat(queueOf(enter(c, popular))).isEqualTo("WAITING 1");
        assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 0");

        // 3분·4분에 둘 다 확인하고, 5분에 A·B의 입장이 끝나면 D, C가 입장한다.
        for (int minute = 0; minute < 2; minute++) {
            clock.advance(Duration.ofMinutes(1));
            assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 0");
            assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 1");
        }
        clock.advance(Duration.ofMinutes(1));
        assertThat(queueOf(check(c, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(check(d, popular))).isEqualTo("ADMITTED 0");

        // 입장이 끝난 A가 다시 서면 맨 뒤다(입장 인원이 찼다). 그 뒤에 선 E보다 앞이고, 다시 보내도 그대로다.
        assertThat(queueOf(enter(a, popular))).isEqualTo("WAITING 0");
        long e = testUsers.create("queue-e", "password-e");
        assertThat(queueOf(enter(e, popular))).isEqualTo("WAITING 1");
        assertThat(queueOf(enter(a, popular))).isEqualTo("WAITING 0");
    }

    @Test
    @DisplayName("R12: 대기열은 공연마다 따로다(한 공연의 입장과 줄이 다른 공연의 입장 수·ahead에 들지 않는다)")
    void queuesArePerPerformance() throws Exception {
        long other = performances.createPerformanceOfWork(work, venue, STARTS_AT.plus(Duration.ofDays(1)), 30000);
        lineUp(a, b, c);

        assertThat(queueOf(enter(d, other))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(enter(c, other))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");
        expectNotInLine(d);
        mockMvc.perform(leave(c, other)).andExpect(status().isNoContent());
        assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");
    }

    @Test
    @DisplayName("R12: 작품의 입장 인원은 DB에서 읽는다. 입장 인원을 줄여도 이미 입장한 사람은 그대로이고, 입장 수가 줄 때까지 새로 입장시키지 않는다")
    void reducingCapacityKeepsAdmittedUsers() throws Exception {
        jdbcTemplate.update("UPDATE works SET admission_capacity = 3 WHERE id = ?", work);
        lineUp(a, b, c);
        assertThat(testQueues.admitted(popular)).hasSize(3);

        jdbcTemplate.update("UPDATE works SET admission_capacity = 1 WHERE id = ?", work);
        assertThat(queueOf(enter(d, popular))).isEqualTo("WAITING 0");
        assertThat(queueOf(check(a, popular))).isEqualTo("ADMITTED 0");
        assertThat(queueOf(check(c, popular))).isEqualTo("ADMITTED 0");

        mockMvc.perform(leave(a, popular)).andExpect(status().isNoContent());
        mockMvc.perform(leave(b, popular)).andExpect(status().isNoContent());
        assertThat(queueOf(check(d, popular))).isEqualTo("WAITING 0");
        mockMvc.perform(leave(c, popular)).andExpect(status().isNoContent());
        assertThat(queueOf(check(d, popular))).isEqualTo("ADMITTED 0");

        jdbcTemplate.update("UPDATE works SET admission_capacity = 2 WHERE id = ?", work);
        assertThat(queueOf(enter(a, popular))).isEqualTo("ADMITTED 0");
    }

    @Test
    @DisplayName("R12: 순서 확인은 줄에 없으면(서지 않음, 나감) 404 NOT_FOUND다")
    void checkWithoutPlaceIsNotFound() throws Exception {
        expectNotInLine(a);
        lineUp(a);
        mockMvc.perform(leave(a, popular)).andExpect(status().isNoContent());
        expectNotInLine(a);
    }

    @Test
    @DisplayName("R12: 나가기는 줄에 없어도, 두 번 보내도, 시작한 공연이어도 204다")
    void leaveIsAlwaysNoContent() throws Exception {
        mockMvc.perform(leave(a, popular)).andExpect(status().isNoContent());
        lineUp(a, b, c);
        mockMvc.perform(leave(c, popular)).andExpect(status().isNoContent());
        mockMvc.perform(leave(c, popular)).andExpect(status().isNoContent());

        clock.setInstant(STARTS_AT);
        mockMvc.perform(leave(a, popular)).andExpect(status().isNoContent());
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));
        mockMvc.perform(leave(b, popular)).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("R12·R7: 대기열 API의 오류 순서: 400(공연 id가 정수가 아님) → 404(공연 없음, 0과 음수 포함) → 409 PERFORMANCE_STARTED")
    void errorOrder() throws Exception {
        for (MockHttpServletRequestBuilder request : List.of(
                post("/api/performances/abc/queue").with(AuthRequests.asUser(a)),
                get("/api/performances/1.5/queue").with(AuthRequests.asUser(a)),
                delete("/api/performances/abc/queue").with(AuthRequests.asUser(a)))) {
            expectProblem(mockMvc.perform(request), 400, "INVALID_INPUT");
        }
        long missing = popular + 1000;
        for (long id : List.of(missing, 0L, -1L)) {
            expectProblem(mockMvc.perform(enter(a, id)), 404, "NOT_FOUND");
            expectProblem(mockMvc.perform(check(a, id)), 404, "NOT_FOUND");
            expectProblem(mockMvc.perform(leave(a, id)), 404, "NOT_FOUND");
        }
        assertThat(testQueues.countKeys()).isZero();
    }

    @Test
    @DisplayName("R6: 토큰 없이 줄 서기·순서 확인·나가기를 부르면 401 AUTH_REQUIRED다(대기열의 GET은 공개 경로 GET /api/performances/**에서 빠진다)")
    void queueRequiresLogin() throws Exception {
        expectProblem(mockMvc.perform(post("/api/performances/{id}/queue", popular)), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(get("/api/performances/{id}/queue", popular)), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(delete("/api/performances/{id}/queue", popular)), 401, "AUTH_REQUIRED");
        // 401이 400·404보다 먼저다.
        expectProblem(mockMvc.perform(get("/api/performances/abc/queue")), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(get("/api/performances/{id}/queue", popular + 1000)), 401, "AUTH_REQUIRED");
        assertThat(testQueues.countKeys()).isZero();
    }

    @Test
    @DisplayName("R6: 대기열을 더해도 공연 상세는 토큰 없이 200이다(줄을 서지 않아도 된다)")
    void performanceDetailStaysPublic() throws Exception {
        mockMvc.perform(get("/api/performances/{id}", popular)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("R7: 시작한 공연(시작 시각과 같거나 이후)에는 줄을 설 수 없다(409 PERFORMANCE_STARTED, 줄에 자리가 생기지 않는다). 1ms 전에는 설 수 있다")
    void cannotEnterStartedPerformance() throws Exception {
        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(enter(a, popular)), 409, "PERFORMANCE_STARTED");
        clock.setInstant(STARTS_AT.plus(Duration.ofHours(2)));
        expectProblem(mockMvc.perform(enter(a, popular)), 409, "PERFORMANCE_STARTED");
        assertThat(testQueues.countKeys()).isZero();

        clock.setInstant(STARTS_AT.minus(ONE_MS));
        assertThat(queueOf(enter(a, popular))).isEqualTo("ADMITTED 0");
    }

    @Test
    @DisplayName("R7: 기다리는 중에 공연이 시작하면 순서 확인이 409 PERFORMANCE_STARTED이고 줄에서 빠진다(입장한 사람도 빠지고, 빈 자리는 다음 사람이 채운다)")
    void checkAfterStartRemovesFromLine() throws Exception {
        clock.setInstant(STARTS_AT.minus(Duration.ofMinutes(1)));
        lineUp(a, b, c, d);
        clock.setInstant(STARTS_AT.minus(Duration.ofSeconds(1)));
        assertThat(queueOf(check(c, popular))).isEqualTo("WAITING 0");

        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(check(c, popular)), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(check(a, popular)), 409, "PERFORMANCE_STARTED");
        // 시작한 공연의 입장은 선점에 쓸 수 없다(선점은 공연 확인이 먼저). 나가기와 같이 빈 자리를 채울 뿐이다.
        assertThat(testQueues.waiting(popular)).isEmpty();
        assertThat(testQueues.admitted(popular)).containsExactlyInAnyOrder(Long.toString(b), Long.toString(d));
    }

    @Test
    @DisplayName("R12: 대기열 키에 공연 시작 + 1시간의 자동 만료가 걸린다(현재 시각에서 남은 시간, 청소만. 판정은 주입한 시각)")
    void keysExpireOneHourAfterStart() throws Exception {
        lineUp(a, b, c);
        long expected = Duration.between(clock.instant(), STARTS_AT.plus(Duration.ofHours(1))).toMillis();
        QueueKeys keys = QueueKeys.of(popular);
        for (String key : List.of(keys.seq(), keys.waiting(), keys.seen(), keys.admitted())) {
            assertThat(testQueues.ttlMillis(key)).as(key).isBetween(expected - 10_000, expected);
        }
    }

    @Test
    @DisplayName("R11: 줄 서기·입장·나가기는 좌석을 바꾸지 않는다(좌석은 그대로 AVAILABLE)")
    void queueDoesNotChangeSeats() throws Exception {
        long seat = performances.addSeat(popular, "A", 1, 1, 1);
        lineUp(a, b, c);
        mockMvc.perform(leave(a, popular));
        assertThat(jdbcTemplate.queryForObject("SELECT status FROM seats WHERE id = ?", String.class, seat)).isEqualTo("AVAILABLE");
        mockMvc.perform(get("/api/performances/{id}", popular))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats[0].status").value("AVAILABLE"));
    }

    private void lineUp(long... users) throws Exception {
        for (long user : users) {
            mockMvc.perform(enter(user, popular)).andExpect(status().isOk());
        }
    }

    private String queueOf(MockHttpServletRequestBuilder request) throws Exception {
        MvcResult result = mockMvc.perform(request).andExpect(status().isOk()).andReturn();
        return QueueRequests.status(result);
    }

    private String body(MockHttpServletRequestBuilder request) throws Exception {
        return mockMvc.perform(request).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private void expectNotInLine(long user) throws Exception {
        expectProblem(mockMvc.perform(check(user, popular)), 404, "NOT_FOUND");
    }

    private static void expectProblem(ResultActions actions, int status, String code) throws Exception {
        actions.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
