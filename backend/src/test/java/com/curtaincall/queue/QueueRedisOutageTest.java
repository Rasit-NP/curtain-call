package com.curtaincall.queue;

import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.HoldRequests.holdWithoutAdmission;
import static com.curtaincall.support.QueueRequests.check;
import static com.curtaincall.support.QueueRequests.enter;
import static com.curtaincall.support.QueueRequests.leave;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.QueueRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestRedis;

/**
 * 대기열 저장소(Redis)가 응답하지 않을 때와 다시 시작할 때(spec 2.6, 결정 0610의 6번·0612). 통합 테스트가 함께 쓰는 Redis 컨테이너를 멈추거나
 * 다시 시작하고, 테스트가 끝나면 늘 되살린다. 멈춤은 {@code docker pause}다(연결은 열려 있고 답이 없어 1초 시간 제한에 걸린다).
 */
class QueueRedisOutageTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** Redis가 답하는지 볼 때 쓰는, 줄에 서지 않는 사용자 id(토큰의 sub). */
    private static final long PROBE_USER = 987_654_321L;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    private long performance;
    private long a1;
    private long a2;
    private long alice;
    private long bob;
    private long carol;
    private long dave;
    private boolean paused;

    @BeforeEach
    void createPerformanceAndUsers() {
        long venue = performances.createVenue("장애관");
        long work = performances.createWork("장애 작품", null, 2);
        performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        alice = testUsers.create("outage-alice", "alice-password");
        bob = testUsers.create("outage-bob", "bob-password");
        carol = testUsers.create("outage-carol", "carol-password");
        dave = testUsers.create("outage-dave", "dave-password");
    }

    @AfterEach
    void bringRedisBack() throws Exception {
        if (paused) {
            TestRedis.unpause(REDIS);
            paused = false;
        }
        awaitQueueAvailable();
    }

    @Test
    @DisplayName("R13: Redis가 응답하지 않으면 선점은 503 QUEUE_UNAVAILABLE이고 좌석이 잡히지 않으며, 줄 서기·순서 확인·나가기도 503이다. 공연 상세·결제·내 예매는 그대로 된다(Redis 컨테이너를 멈춤)")
    void unresponsiveRedisBlocksHoldsOnly() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        long hold = holdId(mockMvc.perform(holdWithoutAdmission(alice, performance, a1)).andExpect(status().isCreated()).andReturn());
        Order order = prepareOrder(alice, hold);
        expectQueue(enter(bob, performance), "ADMITTED 0");

        pauseRedis();

        long started = System.nanoTime();
        expectProblem(mockMvc.perform(holdWithoutAdmission(bob, performance, a2)), 503, "QUEUE_UNAVAILABLE");
        assertThat(Duration.ofNanos(System.nanoTime() - started)).as("1초 시간 제한 뒤 503").isLessThan(Duration.ofSeconds(5));
        assertThat(holds.heldSeatIds(performance)).containsExactly(a1);
        assertThat(holds.countHolds()).isEqualTo(1);
        expectProblem(mockMvc.perform(enter(carol, performance)), 503, "QUEUE_UNAVAILABLE");
        expectProblem(mockMvc.perform(check(bob, performance)), 503, "QUEUE_UNAVAILABLE");
        expectProblem(mockMvc.perform(leave(bob, performance)), 503, "QUEUE_UNAVAILABLE");

        // Redis를 쓰지 않는 요청은 그대로다. 결제 승인 뒤 반납은 실패해도 결제 응답은 201이다.
        mockMvc.perform(get("/api/performances/{id}", performance)).andExpect(status().isOk());
        MvcResult paid = mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated()).andReturn();
        mockMvc.perform(PaymentRequests.reservations(alice)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(PaymentRequests.reservationId(paid)));
        // 상태 확인(6.10)에는 Redis를 넣지 않는다.
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(content().json("{\"status\":\"UP\"}", true));

        TestRedis.unpause(REDIS);
        paused = false;
        awaitQueueAvailable();
        // 되살아나면 503을 받은 선점은 좌석을 잡지 않았다. 멈춘 동안 보낸 대기열 명령(캐럴의 줄 서기, 밥의 나가기, 앨리스의 결제 뒤 반납)은
        // Redis가 이미 받아 두어 되살아난 뒤 실행될 수 있다(결과 모름. 클라이언트가 다시 보내는 것은 아니다, 결정 0620). 어느 쪽이든 자리는 하나다.
        assertThat(holds.countHolds()).isEqualTo(1);
        assertThat(holds.heldSeatIds(performance)).isEmpty();
        assertThat(mockMvc.perform(check(carol, performance)).andReturn().getResponse().getStatus()).isIn(200, 404);
        assertThat(testQueues.admitted(performance).size() + testQueues.waiting(performance).size()).isLessThanOrEqualTo(3);
    }

    @Test
    @DisplayName("R13: Redis가 멈춰도 상태 확인(GET /actuator/health)은 {\"status\":\"UP\"}이다")
    void healthIgnoresRedis() throws Exception {
        pauseRedis();
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(content().json("{\"status\":\"UP\"}", true));
    }

    @Test
    @DisplayName("R12·R13: AOF를 켠 Redis를 다시 시작해도 기다림 순서와 입장이 남는다")
    void restartKeepsOrderAndAdmissions() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        expectQueue(enter(bob, performance), "ADMITTED 0");
        expectQueue(enter(carol, performance), "WAITING 0");
        expectQueue(enter(dave, performance), "WAITING 1");

        TestRedis.restart(REDIS);
        awaitQueueAvailable();

        expectQueue(check(dave, performance), "WAITING 1");
        expectQueue(check(carol, performance), "WAITING 0");
        expectQueue(check(alice, performance), "ADMITTED 0");
        mockMvc.perform(holdWithoutAdmission(bob, performance, a2)).andExpect(status().isCreated());
        mockMvc.perform(leave(alice, performance)).andExpect(status().isNoContent());
        expectQueue(check(carol, performance), "ADMITTED 0");
        long eve = testUsers.create("outage-eve", "eve-password");
        expectQueue(enter(eve, performance), "WAITING 1");
    }

    private void pauseRedis() {
        TestRedis.pause(REDIS);
        paused = true;
    }

    /** 다시 연결될 때까지 기다린다(Lettuce가 뒤에서 다시 연결한다. 끊긴 동안의 명령은 503으로 바로 거절된다). */
    private void awaitQueueAvailable() throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(30).toNanos();
        while (System.nanoTime() < deadline) {
            // 줄에 없는 사용자의 순서 확인: Redis가 답하면 404, 아니면 503이다.
            if (mockMvc.perform(check(PROBE_USER, performance)).andReturn().getResponse().getStatus() != 503) {
                return;
            }
            Thread.sleep(200);
        }
        throw new IllegalStateException("Redis가 30초 안에 다시 응답하지 않았다");
    }

    private void expectQueue(MockHttpServletRequestBuilder request, String expected) throws Exception {
        assertThat(QueueRequests.status(mockMvc.perform(request).andExpect(status().isOk()).andReturn())).isEqualTo(expected);
    }

    private static void expectProblem(ResultActions actions, int status, String code) throws Exception {
        actions.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
