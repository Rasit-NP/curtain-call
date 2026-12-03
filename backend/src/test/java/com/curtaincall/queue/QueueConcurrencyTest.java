package com.curtaincall.queue;

import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.HoldRequests.holdWithoutAdmission;
import static com.curtaincall.support.QueueRequests.check;
import static com.curtaincall.support.QueueRequests.enter;
import static com.curtaincall.support.QueueRequests.leave;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import com.curtaincall.support.ControllableQueueStore;
import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.QueueRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPerformances;

/**
 * 동시에 오는 대기열 요청(R12, spec 2.4)과 선점의 입장 확인(R13)의 순서. {@link CountDownLatch}로 여러 스레드를 동시에 출발시키고, 응답과
 * Redis·DB의 최종 상태를 함께 본다. 대기열 판정은 Redis의 Lua 스크립트 하나라 끼어들 수 없다(결정 0611의 2번). 스크립트를 여러 명령으로 나누면
 * 이 테스트가 반복 중에 실패해야 한다. 경합은 확률적이라 반복마다 공연을 새로 만든다.
 */
class QueueConcurrencyTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Duration ADMISSION = Duration.ofMinutes(5);
    private static final int REPETITIONS = 20;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private DatabaseLocks databaseLocks;

    private long venue;

    @BeforeEach
    void createVenue() {
        venue = performances.createVenue("동시 대기열관");
    }

    @Test
    @DisplayName("R12: 같은 사용자의 줄 서기를 여러 창에서 동시에 보내도 자리는 하나다(모두 같은 상태, 뒤 사용자의 ahead가 하나만 는다)")
    void sameUserManyWindowsGetsOnePlace() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance(round, 1);
            List<Long> users = createUsers("windows-" + round, 3);
            long admitted = users.get(0);
            long user = users.get(1);
            long later = users.get(2);
            expectQueue(enter(admitted, performance), "ADMITTED 0");

            List<MvcResult> results = concurrently(IntStream.range(0, 10).mapToObj(i -> enter(user, performance)).toList());

            assertThat(results).allSatisfy(result -> assertThat(QueueRequests.status(result)).isEqualTo("WAITING 0"));
            assertThat(testQueues.waiting(performance)).containsExactly(Long.toString(user));
            expectQueue(enter(later, performance), "WAITING 1");
        }
    }

    @Test
    @DisplayName("R12: 입장 자리가 하나 남았을 때 여러 사용자의 줄 서기·순서 확인이 동시에 와도 입장 수는 입장 인원을 넘지 않는다(반복)")
    void capacityHoldsUnderConcurrentEnterAndCheck() throws Exception {
        int capacity = 3;
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance(round, capacity);
            List<Long> users = createUsers("capacity-" + round, 23);
            // 3명 입장, 10명 기다림. 입장한 사람 하나가 나가는 것과 기다리는 10명의 확인, 새로 오는 10명의 줄 서기가 함께 온다.
            for (long user : users.subList(0, 13)) {
                mockMvc.perform(enter(user, performance)).andExpect(status().isOk());
            }
            long firstWaiting = users.get(3);
            List<RequestBuilder> requests = new ArrayList<>();
            requests.add(leave(users.get(0), performance));
            users.subList(3, 13).forEach(user -> requests.add(check(user, performance)));
            users.subList(13, 23).forEach(user -> requests.add(enter(user, performance)));

            List<MvcResult> results = concurrently(requests);

            assertThat(results).allSatisfy(result -> assertThat(result.getResponse().getStatus()).isIn(200, 204));
            long admittedInResponses = results.stream()
                    .filter(result -> result.getResponse().getStatus() == 200)
                    .filter(result -> QueueRequests.status(result).equals("ADMITTED 0"))
                    .count();
            assertThat(admittedInResponses).as("입장으로 답한 기다리던·새 사용자 수").isLessThanOrEqualTo(1);
            assertThat(testQueues.admitted(performance)).as("입장 수").hasSize(capacity)
                    .contains(Long.toString(firstWaiting)).doesNotContain(Long.toString(users.get(0)));
            assertThat(testQueues.waiting(performance)).hasSize(19);
        }
    }

    @Test
    @DisplayName("R12: 여러 사용자가 동시에 줄 서면 순번이 모두 다르고, 반납할 때마다 먼저 줄 선 사람부터 입장한다")
    void concurrentEntriesGetDistinctOrder() throws Exception {
        long performance = newPerformance(0, 1);
        List<Long> users = createUsers("order", 21);
        long first = users.getFirst();
        expectQueue(enter(first, performance), "ADMITTED 0");
        List<Long> waiting = users.subList(1, 21);

        List<MvcResult> results = concurrently(waiting.stream().map(user -> enter(user, performance)).toList());

        List<Long> aheads = results.stream().map(result -> Long.parseLong(QueueRequests.status(result).split(" ")[1])).toList();
        assertThat(aheads).containsExactlyInAnyOrderElementsOf(IntStream.range(0, 20).mapToObj(Long::valueOf).toList());
        List<Long> byAhead = new ArrayList<>(waiting);
        byAhead.sort((x, y) -> Long.compare(aheads.get(waiting.indexOf(x)), aheads.get(waiting.indexOf(y))));

        long admitted = first;
        for (long next : byAhead) {
            mockMvc.perform(leave(admitted, performance)).andExpect(status().isNoContent());
            expectQueue(check(next, performance), "ADMITTED 0");
            admitted = next;
        }
    }

    @Test
    @DisplayName("R1: 같은 공연에 입장한 사용자들이 같은 좌석을 동시에 선점하면 한 명만 201이고 나머지는 409 SEAT_ALREADY_HELD다(대기열을 거쳐도 R1은 DB 잠금이 지킨다)")
    void admittedUsersRaceForTheSameSeat() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance(round, 10);
            long seat = performances.addSeat(performance, "A", 1, 1, 1);
            List<Long> users = createUsers("r1-" + round, 10);
            for (long user : users) {
                expectQueue(enter(user, performance), "ADMITTED 0");
            }

            List<MvcResult> results = concurrently(users.stream().map(user -> holdWithoutAdmission(user, performance, seat)).toList());

            assertThat(results.stream().filter(result -> result.getResponse().getStatus() == 201)).hasSize(1);
            assertThat(results.stream().filter(result -> result.getResponse().getStatus() == 409)
                    .map(result -> com.curtaincall.support.HoldRequests.code(result))).hasSize(9).containsOnly("SEAT_ALREADY_HELD");
            assertThat(holds.countHolds(performance)).isEqualTo(1);
        }
    }

    @Test
    @DisplayName("R13: 입장 만료 직전에 입장 확인을 통과한 선점은 사용자 행 잠금을 기다리는 동안 만료 시각이 지나도 201이다")
    void admissionCheckedBeforeWaitingForLock() throws Exception {
        long performance = newPerformance(0, 2);
        long seat = performances.addSeat(performance, "A", 1, 1, 1);
        long alice = testUsers.create("lock-alice", "alice-password");
        Instant admittedAt = clock.instant();
        expectQueue(enter(alice, performance), "ADMITTED 0");
        clock.setInstant(admittedAt.plus(ADMISSION).minusMillis(1));

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection connection = openDirectConnection()) {
            connection.setAutoCommit(false);
            lockUserRow(connection, alice);
            Future<MvcResult> request = executor.submit(() -> mockMvc.perform(holdWithoutAdmission(alice, performance, seat)).andReturn());
            assertThat(databaseLocks.awaitLockWaitersOrDone(1, Duration.ofSeconds(10), request))
                    .as("선점이 사용자 행 잠금을 기다림").isEqualTo(DatabaseLocks.Observed.WAITING_FOR_LOCK);

            clock.setInstant(admittedAt.plus(ADMISSION).plusSeconds(30));
            connection.commit();

            MvcResult result = request.get(10, TimeUnit.SECONDS);
            assertThat(result.getResponse().getStatus()).isEqualTo(201);
            assertThat(holds.seatHoldId(seat)).isEqualTo(holdId(result));
        } finally {
            executor.shutdownNow();
        }
        // 그 뒤의 선점은 입장이 끝났다.
        long a2 = performances.addSeat(performance, "A", 2, 1, 2);
        assertThat(mockMvc.perform(holdWithoutAdmission(alice, performance, a2)).andReturn().getResponse().getStatus()).isEqualTo(409);
    }

    @Test
    @DisplayName("R7: 공연 시작 직전에 확인을 통과한 선점도 사용자 행 잠금을 기다리는 동안 공연이 시작하면, 잠근 뒤의 현재 시각으로 판정해 409 PERFORMANCE_STARTED이고 좌석을 잡지 않는다")
    void performanceStartRecheckedAfterWaitingForLock() throws Exception {
        long performance = newPerformance(0, 2);
        long seat = performances.addSeat(performance, "A", 1, 1, 1);
        long alice = testUsers.create("start-alice", "alice-password");
        clock.setInstant(STARTS_AT.minusSeconds(60));
        expectQueue(enter(alice, performance), "ADMITTED 0");
        clock.setInstant(STARTS_AT.minusMillis(1));

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection connection = openDirectConnection()) {
            connection.setAutoCommit(false);
            lockUserRow(connection, alice);
            Future<MvcResult> request = executor.submit(() -> mockMvc.perform(holdWithoutAdmission(alice, performance, seat)).andReturn());
            assertThat(databaseLocks.awaitLockWaitersOrDone(1, Duration.ofSeconds(10), request))
                    .as("선점이 사용자 행 잠금을 기다림").isEqualTo(DatabaseLocks.Observed.WAITING_FOR_LOCK);

            // 잠금을 기다리는 동안 공연이 시작한다(입장 만료 시각은 아직 멀다).
            clock.setInstant(STARTS_AT);
            connection.commit();

            MvcResult result = request.get(10, TimeUnit.SECONDS);
            assertThat(result.getResponse().getStatus()).isEqualTo(409);
            assertThat(com.curtaincall.support.HoldRequests.code(result)).isEqualTo("PERFORMANCE_STARTED");
            assertThat(holds.countHolds(performance)).isZero();
            assertThat(holds.seatHoldId(seat)).isNull();
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("R13: 입장 확인은 DB 트랜잭션 전에 한다(Redis 응답을 늦추는 동안 같은 좌석을 담은 다른 사용자의 선점이 기다리지 않는다)")
    void admissionCheckHoldsNoDatabaseLock() throws Exception {
        long performance = newPerformance(0, 2);
        long seat = performances.addSeat(performance, "A", 1, 1, 1);
        long slow = testUsers.create("slow-redis", "slow-password");
        long fast = testUsers.create("fast-redis", "fast-password");
        expectQueue(enter(slow, performance), "ADMITTED 0");
        expectQueue(enter(fast, performance), "ADMITTED 0");

        ControllableQueueStore.Pause pause = queueStore.pauseNextAdmission();
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> slowRequest = executor.submit(() -> mockMvc.perform(holdWithoutAdmission(slow, performance, seat)).andReturn());
            assertThat(pause.awaitEntered(Duration.ofSeconds(10))).as("느린 사용자의 입장 확인이 멈춤").isTrue();

            // 느린 사용자가 입장 확인에서 멈춘 동안 다른 사용자의 같은 좌석 선점은 잠금을 기다리지 않고 끝난다.
            // 확인이 잠금 뒤에 있으면 빠른 선점이 느린 선점의 잠금을 기다려 5초 안에 끝나지 않는다.
            Future<MvcResult> fastRequest = executor.submit(() -> mockMvc.perform(holdWithoutAdmission(fast, performance, seat)).andReturn());
            MvcResult fastResult = fastRequest.get(5, TimeUnit.SECONDS);
            assertThat(fastResult.getResponse().getStatus()).isEqualTo(201);
            assertThat(databaseLocks.lockWaiters()).isZero();

            pause.resume();
            MvcResult slowResult = slowRequest.get(10, TimeUnit.SECONDS);
            assertThat(slowResult.getResponse().getStatus()).isEqualTo(409);
            assertThat(com.curtaincall.support.HoldRequests.code(slowResult)).isEqualTo("SEAT_ALREADY_HELD");
        } finally {
            pause.resume();
            executor.shutdownNow();
        }
    }

    @Test
    @DisplayName("R13: 같은 사용자의 반납과 선점이 겹치면 Redis가 먼저 처리한 쪽대로다(반납이 먼저면 ADMISSION_REQUIRED, 확인이 먼저면 201, 500은 없다)")
    void leaveRacingWithHold() throws Exception {
        for (int round = 0; round < REPETITIONS; round++) {
            long performance = newPerformance(round, 2);
            long seat = performances.addSeat(performance, "A", 1, 1, 1);
            long user = testUsers.create("race-" + round, "race-password");
            expectQueue(enter(user, performance), "ADMITTED 0");

            List<MvcResult> results = concurrently(List.of(leave(user, performance), holdWithoutAdmission(user, performance, seat)));

            assertThat(results.get(0).getResponse().getStatus()).isEqualTo(204);
            MvcResult hold = results.get(1);
            assertThat(hold.getResponse().getStatus()).isIn(201, 409);
            if (hold.getResponse().getStatus() == 409) {
                assertThat(com.curtaincall.support.HoldRequests.code(hold)).isEqualTo("ADMISSION_REQUIRED");
                assertThat(holds.countHolds(performance)).isZero();
            }
            assertThat(testQueues.admitted(performance)).isEmpty();
        }
    }

    private void expectQueue(RequestBuilder request, String expected) throws Exception {
        assertThat(QueueRequests.status(mockMvc.perform(request).andExpect(status().isOk()).andReturn())).isEqualTo(expected);
    }

    private long newPerformance(int round, int capacity) {
        long work = performances.createWork("동시 대기열 작품 " + round + "-" + capacity + "-" + System.nanoTime(), null, capacity);
        return performances.createPerformanceOfWork(work, venue, STARTS_AT.plus(Duration.ofMinutes(round)), 30000);
    }

    private List<Long> createUsers(String prefix, int count) {
        return IntStream.range(0, count).mapToObj(i -> testUsers.create(prefix + "-" + i, "password-" + i)).toList();
    }

    private static void lockUserRow(Connection connection, long userId) throws Exception {
        try (PreparedStatement statement = connection.prepareStatement("SELECT id FROM users WHERE id = ? FOR UPDATE")) {
            statement.setLong(1, userId);
            statement.executeQuery().close();
        }
    }

    private List<MvcResult> concurrently(List<? extends RequestBuilder> requests) throws Exception {
        int count = requests.size();
        ExecutorService executor = Executors.newFixedThreadPool(count);
        CountDownLatch ready = new CountDownLatch(count);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (RequestBuilder request : requests) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return mockMvc.perform(request).andReturn();
                }));
            }
            assertThat(ready.await(10, TimeUnit.SECONDS)).as("모든 요청 스레드가 준비됨").isTrue();
            start.countDown();
            List<MvcResult> results = new ArrayList<>();
            for (Future<MvcResult> future : futures) {
                results.add(future.get(30, TimeUnit.SECONDS));
            }
            return results;
        } finally {
            executor.shutdownNow();
        }
    }
}
