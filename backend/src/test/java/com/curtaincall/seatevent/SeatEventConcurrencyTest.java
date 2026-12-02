package com.curtaincall.seatevent;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.HoldRequests.release;
import static com.curtaincall.support.PaymentRequests.confirm;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import com.curtaincall.payment.infra.FakeTossPayments;
import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.DatabaseLocks.Observed;
import com.curtaincall.support.SeatEventIntegrationTest;
import com.curtaincall.support.SseClient;
import com.curtaincall.support.TestPerformances;
import com.jayway.jsonpath.JsonPath;

/**
 * 좌석 알림의 동시성(R11, spec 2.4): 커밋된 변경만 알리고, 여러 사용자가 동시에 좌석을 바꿔도 받은 알림을 차례로 반영하면 서버의 좌석 상태와 같아진다.
 *
 * <p>커밋 전후는 가짜 토스의 승인·결제 취소을 멈추거나(결정 0143의 래치) 예매 테이블을 잠가 결제를 커밋 직전에 세워 만든다. 동시 변경은 CountDownLatch로 함께 출발시키고 여러 번 반복한다.
 */
class SeatEventConcurrencyTest extends SeatEventIntegrationTest {

    /** 한국 시간 2026-12-20 19:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final int ROUNDS = 8;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private DatabaseLocks locks;

    private ExecutorService executor;
    private long venue;
    private long performance;
    private long a1;
    private long a2;
    private long a5;
    private long alice;
    private long bob;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(8);
        venue = performances.createVenue("동시알림홀");
        performance = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT, 30000);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a5 = performances.addSeat(performance, "A", 5, 1, 5);
        alice = testUsers.create("alice", "alice-password");
        bob = testUsers.create("bob", "bob-password");
    }

    @AfterEach
    void tearDown() {
        // 실패한 테스트가 멈춘 결제·환불을 남기지 않게 푼다.
        toss.reset();
        executor.shutdownNow();
    }

    @Test
    @DisplayName("R11: 결제가 토스 승인을 기다리는 동안(커밋 전)에는 그 좌석의 알림이 없고(뒤의 선점 알림만 온다), 커밋되면 SOLD가 온다(래치로 멈춤)")
    void noEventWhilePaymentIsPending() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));

        clock.advance(ONE_SECOND);
        FakeTossPayments.Pause pause = toss.confirms().pauseNext();
        Future<MvcResult> payment = submit(confirm(prepareOrder(alice, aliceHold)));
        assertThat(pause.awaitEntered(WAIT)).as("결제가 판정을 통과해 토스 승인에서 멈춤").isTrue();
        mockMvc.perform(hold(bob, performance, a2)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "HELD"));

        clock.advance(ONE_SECOND);
        pause.resume();
        assertThat(statusOf(payment)).isEqualTo(201);
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "SOLD"));
    }

    @Test
    @DisplayName("R11: 예매 취소가 토스 결제 취소를 기다리는 동안(커밋 전)에는 그 좌석의 알림이 없고(뒤의 선점 알림만 온다), 커밋되면 AVAILABLE이 온다(래치로 멈춤)")
    void noEventWhileRefundIsPending() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1, a2)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD", a2, "HELD"));
        clock.advance(ONE_SECOND);
        long reservation = reservationId(prepareAndConfirm(alice, aliceHold).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "SOLD", a2, "SOLD"));

        clock.advance(ONE_SECOND);
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> cancellation = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("취소가 판정을 통과해 토스 결제 취소에서 멈춤").isTrue();
        mockMvc.perform(hold(bob, performance, a5)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a5, "HELD"));

        clock.advance(ONE_SECOND);
        pause.resume();
        assertThat(statusOf(cancellation)).isEqualTo(204);
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "AVAILABLE", a2, "AVAILABLE"));
    }

    /**
     * NOTIFY가 좌석을 바꾼 트랜잭션 안에 있어야 한다. 결제는 좌석을 판 뒤 예매를 넣는데, 테스트가 예매 테이블을 잠가 그 INSERT에서 결제를 세운다(좌석을 바꾸고 커밋하기 전).
     * NOTIFY가 트랜잭션 밖에서 바로 나가면, 서버는 그 알림을 받아 아직 HELD인 좌석을 읽고 보낼 것이 없다고 끝내며 커밋 뒤에는 알림이 오지 않는다.
     */
    @Test
    @DisplayName("R11: 좌석을 바꾼 트랜잭션의 알림은 커밋된 뒤에 전해진다: 결제가 좌석을 바꾸고 커밋 직전에 멈춘 동안 다른 변경을 알려도 그 좌석은 없고, 커밋되면 SOLD가 온다")
    void notifyIsDeliveredAfterCommit() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));
        clock.advance(ONE_SECOND);

        Future<MvcResult> payment;
        try (Connection blocker = openDirectConnection()) {
            blocker.setAutoCommit(false);
            try (Statement statement = blocker.createStatement()) {
                statement.execute("LOCK TABLE reservations IN SHARE MODE");
            }
            payment = submit(confirm(prepareOrder(alice, aliceHold)));
            Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, payment);
            assertThat(observed).as("결제가 예매를 넣다가 테이블 잠금을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);

            mockMvc.perform(hold(bob, performance, a2)).andExpect(status().isCreated());
            assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "HELD"));
            clock.advance(ONE_SECOND);
            blocker.rollback();
        }

        assertThat(statusOf(payment)).isEqualTo(201);
        assertThat(nextSeatsAdvancing(client)).isEqualTo(Map.of(a1, "SOLD"));
    }

    @Test
    @DisplayName("R11: 여러 사용자가 한 공연의 여러 좌석을 동시에 선점·해제·결제해도, 받은 알림을 차례로 반영한 좌석 상태가 모두 끝난 뒤의 공연 상세(6.3)와 같다(8회 반복)")
    void eventsConvergeToPerformanceDetail() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long roundPerformance = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT.plus(Duration.ofDays(round + 1)), 30000);
            long[] seats = new long[6];
            for (int i = 0; i < seats.length; i++) {
                seats[i] = performances.addSeat(roundPerformance, "B", i + 1, 1, i + 1);
            }
            long marker = performances.addSeat(roundPerformance, "C", 1, 2, 1);
            long[] users = new long[7];
            for (int i = 0; i < users.length; i++) {
                users[i] = testUsers.create("r" + round + "u" + i, "password-" + i);
            }
            // 미리 잡아 둔 선점: 동시에 해제·결제할 것.
            long releasing = holdId(mockMvc.perform(hold(users[0], roundPerformance, seats[0])).andExpect(status().isCreated()).andReturn());
            long paying = holdId(mockMvc.perform(hold(users[1], roundPerformance, seats[1], seats[2])).andExpect(status().isCreated()).andReturn());

            SseClient client = subscribe(roundPerformance);
            Map<Long, String> screen = seatStatuses(roundPerformance);

            List<RequestBuilder> requests = List.of(
                    release(users[0], releasing),
                    confirm(prepareOrder(users[1], paying)),
                    hold(users[2], roundPerformance, seats[0], seats[3]),
                    hold(users[3], roundPerformance, seats[3], seats[4]),
                    hold(users[4], roundPerformance, seats[0]),
                    hold(users[5], roundPerformance, seats[5], seats[4]),
                    hold(users[0], roundPerformance, seats[5]));
            for (Future<MvcResult> result : submitTogether(requests, round)) {
                assertThat(statusOf(result)).as("반복 " + round).isIn(201, 204, 409);
            }

            // 표지: 앞의 변경이 모두 커밋된 뒤의 선점. 알림은 커밋 순서로 오므로 표지가 든 알림까지 받으면 앞의 변경도 모두 받았다.
            mockMvc.perform(hold(users[6], roundPerformance, marker)).andExpect(status().isCreated());
            Map<Long, String> last;
            do {
                last = nextSeatsAdvancing(client);
                screen.putAll(last);
            } while (!last.containsKey(marker));

            assertThat(screen).as("반복 " + round + ": 알림을 반영한 화면 = 공연 상세").isEqualTo(seatStatuses(roundPerformance));
            client.close();
            seatEvents.closeAll();
        }
    }

    private Map<Long, String> seatStatuses(long performanceId) throws Exception {
        String body = mockMvc.perform(get("/api/performances/{id}", performanceId)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$.seats[*].id");
        List<String> statuses = JsonPath.read(body, "$.seats[*].status");
        Map<Long, String> seats = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            seats.put(ids.get(i).longValue(), statuses.get(i));
        }
        return seats;
    }

    private Future<MvcResult> submit(RequestBuilder request) {
        return executor.submit(() -> mockMvc.perform(request).andReturn());
    }

    /** 요청들을 래치로 함께 출발시킨다. 반복마다 몇 요청을 0~4ms 늦춰 겹치는 순서를 바꾼다. */
    private List<Future<MvcResult>> submitTogether(List<RequestBuilder> requests, int round) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> results = new ArrayList<>();
        for (int i = 0; i < requests.size(); i++) {
            RequestBuilder request = requests.get(i);
            long delayMillis = (round + i) % 3 * 2L;
            results.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                TimeUnit.MILLISECONDS.sleep(delayMillis);
                return mockMvc.perform(request).andReturn();
            }));
        }
        assertThat(ready.await(WAIT.toMillis(), TimeUnit.MILLISECONDS)).isTrue();
        start.countDown();
        return results;
    }

    private static int statusOf(Future<MvcResult> result) throws Exception {
        return result.get(WAIT.toMillis(), TimeUnit.MILLISECONDS).getResponse().getStatus();
    }
}
