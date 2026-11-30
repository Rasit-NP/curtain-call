package com.curtaincall.seatevent.api;

import static com.curtaincall.support.HoldRequests.hold;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import com.curtaincall.seatevent.application.SeatEventService;
import com.curtaincall.seatevent.application.SeatEventSink;
import com.curtaincall.support.SeatEventIntegrationTest;
import com.curtaincall.support.SseClient;
import com.curtaincall.support.TestPerformances;
import com.jayway.jsonpath.JsonPath;
import com.zaxxer.hikari.HikariDataSource;

/**
 * 좌석 알림 연결 자체(spec 6.16): 연결 전 오류와 순서, 주석 줄, 연결 수 한도, 시간 제한 없음, DB 연결을 잡지 않음, 공개 연결(R6), 시작한 공연(R7).
 * 알림의 내용은 SeatEventNotificationTest, 동시성은 SeatEventConcurrencyTest가 본다.
 */
class SeatEventApiTest extends SeatEventIntegrationTest {

    /** 한국 시간 2026-12-20 19:00. 시계의 기본 시각(2026-12-01)보다 뒤다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");

    @Autowired
    private TestPerformances performances;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SeatEventService seatEventService;

    private long performance;
    private long a1;
    private long a2;
    private long bob;

    @BeforeEach
    void setUp() {
        long venue = performances.createVenue("알림홀");
        performance = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT, 30000);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        bob = testUsers.create("bob", "bob-password");
    }

    @Test
    @DisplayName("R6: 좌석 알림(GET /api/performances/{id}/seat-events)은 토큰 없이 연결된다: 200, Content-Type text/event-stream(UTF-8), 바로 ': connected'")
    void connectsWithoutToken() {
        SseClient client = connect(performance);

        assertThat(client.status()).isEqualTo(200);
        MediaType contentType = MediaType.parseMediaType(client.headers().firstValue("Content-Type").orElseThrow());
        assertThat(contentType.isCompatibleWith(MediaType.TEXT_EVENT_STREAM)).as(contentType.toString()).isTrue();
        assertThat(contentType.getCharset()).hasToString("UTF-8");
        SseClient.Frame first = client.nextFrame(SseClient.WAIT);
        assertThat(first).isNotNull();
        assertThat(first.raw()).isEqualTo(": connected\n\n");
    }

    @Test
    @DisplayName("R6: 좌석 알림의 비동기로 이어지는 응답(async dispatch)도 인증 검사에 막히지 않는다: started 뒤 서버가 닫은 응답이 토큰 없이 200으로 끝난다")
    void asyncDispatchIsNotBlockedBySecurity() throws Exception {
        MvcResult result = mockMvc.perform(get(seatEventsPath(performance)).accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(request().asyncStarted())
                .andReturn();

        clock.setInstant(STARTS_AT);
        seatEvents.runDue();
        result.getAsyncResult(SseClient.WAIT.toMillis());

        mockMvc.perform(asyncDispatch(result)).andExpect(status().isOk());
        assertThat(result.getResponse().getContentAsString())
                .isEqualTo(": connected\n\nevent: started\ndata: {}\n\n")
                .doesNotContain("AUTH_REQUIRED");
    }

    @Test
    @DisplayName("연결하면 바로 ': connected'를, 그 뒤 15초마다 ': ping'을 보낸다(14.999초에는 없음). 이벤트에 id가 없고 Last-Event-ID 헤더는 쓰지 않는다")
    void commentsAndNoEventId() throws Exception {
        SseClient client = connect(performance, "Last-Event-ID", "42");
        assertThat(client.status()).isEqualTo(200);
        assertThat(client.nextComment(SseClient.WAIT)).isEqualTo("connected");

        advance(Duration.ofMillis(14_999));
        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());
        SseClient.Frame event = client.nextEvent(SseClient.WAIT);
        assertThat(event.raw()).as("이벤트에 id 줄이 없다").doesNotContain("id:");
        assertThat(client.received()).as("14.999초에는 ping이 없다").extracting(SseClient.Frame::comment)
                .containsExactly("connected", null);

        advance(Duration.ofMillis(1));
        assertThat(client.nextComment(SseClient.WAIT)).isEqualTo("ping");
        advance(FIFTEEN_SECONDS);
        assertThat(client.nextComment(SseClient.WAIT)).isEqualTo("ping");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"abc", "1.5", "0x2", "9223372036854775808"})
    @DisplayName("performanceId가 정수가 아니면 400 INVALID_INPUT이고, Accept: text/event-stream이어도 ProblemDetail(code)로 응답한다")
    void invalidPerformanceId(String id) {
        SseClient client = connect(id);

        assertProblem(client, 400, "INVALID_INPUT");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"0", "-1", "999999"})
    @DisplayName("없는 공연(0, 음수 포함)은 404 NOT_FOUND이고, Accept: text/event-stream이어도 ProblemDetail(code)로 응답한다")
    void missingPerformance(String id) {
        SseClient client = connect(id);

        assertProblem(client, 404, "NOT_FOUND");
    }

    @Test
    @DisplayName("R7: 시작 1초 전에는 좌석 알림에 연결된다(200 text/event-stream)")
    void connectsOneSecondBeforeStart() {
        clock.setInstant(STARTS_AT.minusSeconds(1));

        SseClient client = connect(performance);

        assertThat(client.status()).isEqualTo(200);
        assertThat(client.nextComment(SseClient.WAIT)).isEqualTo("connected");
    }

    @ParameterizedTest(name = "시작 + {0}초")
    @ValueSource(ints = {0, 1})
    @DisplayName("R7: 시작 시각과 같거나 이후면 좌석 알림 연결은 409 PERFORMANCE_STARTED이고 ProblemDetail로 응답한다(Accept: text/event-stream이어도)")
    void startedPerformanceIsRejected(int secondsAfterStart) {
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        SseClient client = connect(performance);

        assertProblem(client, 409, "PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("R7: 없는 공연의 좌석 알림 연결은 시작 시각과 상관없이 404 NOT_FOUND다(404가 R7보다 먼저)")
    void missingPerformanceBeforeStarted() {
        clock.setInstant(STARTS_AT.plusSeconds(1));

        assertProblem(connect(performance + 1000), 404, "NOT_FOUND");
    }

    @Test
    @DisplayName("R7: 연결 수가 한도여도 시작한 공연이면 409 PERFORMANCE_STARTED다(409가 503보다 먼저)")
    void startedBeforeLimit() {
        for (int i = 0; i < MAX_CONNECTIONS; i++) {
            subscribe(performance);
        }
        clock.setInstant(STARTS_AT);

        assertProblem(connect(performance), 409, "PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("연결 수가 한도면 새 연결은 503 CONNECTION_LIMIT_EXCEEDED이고 이미 있는 연결은 알림을 계속 받으며, 화면이 닫혀 쓰기가 실패한 연결은 빠져 다시 연결할 수 있다(한도는 설정으로 작게)")
    void connectionLimit() throws Exception {
        List<SseClient> open = new ArrayList<>();
        for (int i = 0; i < MAX_CONNECTIONS; i++) {
            open.add(subscribe(performance));
        }

        assertProblem(connect(performance), 503, "CONNECTION_LIMIT_EXCEEDED");

        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());
        for (SseClient client : open) {
            assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));
        }

        // 화면을 닫는다. 서버는 다음 쓰기(15초마다의 주석 줄)가 실패할 때 알아차린다. 끊긴 소켓에는 첫 쓰기가 성공할 수도 있어 몇 번 돌린다.
        open.getFirst().close();
        long deadline = System.nanoTime() + SseClient.WAIT.toNanos();
        while (seatEvents.connectionCount() == MAX_CONNECTIONS && System.nanoTime() < deadline) {
            advance(FIFTEEN_SECONDS);
            Thread.sleep(50);
        }
        assertThat(seatEvents.connectionCount()).isEqualTo(MAX_CONNECTIONS - 1);
        subscribe(performance);
        assertProblem(connect(performance), 503, "CONNECTION_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("연결은 비동기 요청의 시간 제한으로 끊기지 않는다(MVC 시간 제한 500ms보다 오래 연 뒤에도 알림이 온다)")
    void noAsyncTimeout() throws Exception {
        SseClient client = subscribe(performance);

        assertThat(client.nextFrame(Duration.ofMillis(1500))).as("1.5초 동안 아무것도 오지 않고 끊기지도 않는다").isNull();
        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));
    }

    @Test
    @DisplayName("R11: 좌석 알림 연결은 열려 있는 동안 DB 연결을 잡지 않는다(DB 연결 풀 4개보다 많은 알림 연결 5개를 연 뒤에도 공연 상세·선점이 되고 쓰는 DB 연결이 없다)")
    void connectionsDoNotHoldDatabaseConnections() throws Exception {
        List<SseClient> open = new ArrayList<>();
        for (int i = 0; i < MAX_CONNECTIONS; i++) {
            open.add(subscribe(performance));
        }

        HikariDataSource pool = dataSource.unwrap(HikariDataSource.class);
        assertThat(pool.getMaximumPoolSize()).isLessThan(MAX_CONNECTIONS);
        assertThat(pool.getHikariPoolMXBean().getActiveConnections()).as("알림 연결이 잡은 DB 연결").isZero();

        mockMvc.perform(get("/api/performances/{id}", performance)).andExpect(status().isOk());
        mockMvc.perform(hold(bob, performance, a1, a2)).andExpect(status().isCreated());
        for (SseClient client : open) {
            assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD", a2, "HELD"));
        }
    }

    @Test
    @DisplayName("연결이 끝났다는 콜백(화면이 닫혀 서블릿 컨테이너가 알린 경우)을 부르면 그 연결을 수에서 빼고, 여러 번 불러도 한 번만 뺀다")
    void closeCallbackRemovesConnection() {
        Runnable closeFirst = seatEventService.open(performance, new SilentSink());
        seatEventService.open(performance, new SilentSink());
        assertThat(seatEvents.connectionCount()).isEqualTo(2);

        closeFirst.run();
        closeFirst.run();

        assertThat(seatEvents.connectionCount()).isEqualTo(1);
    }

    /** 쓰기를 모두 받아 버리는 연결(웹 계층 없이 서비스로 연결할 때). */
    private static final class SilentSink implements SeatEventSink {

        @Override
        public boolean send(String frame) {
            return true;
        }

        @Override
        public void close() {
        }
    }

    private static void assertProblem(SseClient client, int status, String code) {
        assertThat(client.status()).isEqualTo(status);
        MediaType contentType = MediaType.parseMediaType(client.headers().firstValue("Content-Type").orElseThrow());
        assertThat(contentType.isCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)).as(contentType.toString()).isTrue();
        String body = client.body();
        assertThat(JsonPath.<Integer>read(body, "$.status")).isEqualTo(status);
        assertThat(JsonPath.<String>read(body, "$.code")).isEqualTo(code);
    }
}
