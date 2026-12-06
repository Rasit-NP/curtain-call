package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.RequestBuilder;

import com.curtaincall.payment.infra.FakeTossPayments;
import com.curtaincall.support.DatabaseLocks;
import com.curtaincall.support.DatabaseLocks.Observed;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestStaff;
import com.jayway.jsonpath.JsonPath;

/**
 * 입장 처리의 동시성(Issue #175, R15·R9·R10, spec 2.4, 결정 0703). 입장 처리는 예매 행 하나만 잠그고 잠근 뒤 다시 읽어 판정한다.
 * 같은 예매의 입장 처리·취소·선물은 이 행에서 한 줄로 선다.
 *
 * <p>먼저 온 요청을 정하려고 테스트가 다른 연결로 예매 행을 잠가 두고(래치, 결정 0143) 요청을 차례로 보내 잠금을 기다리게 한 뒤 푼다. PostgreSQL은 행 잠금을 기다린 순서대로 준다.
 * 취소가 먼저인 경우는 가짜 토스의 결제 취소를 멈춰(예매 행을 쥔 채) 만든다.
 *
 * <p>공연은 한국 2026-12-01 21:00이라 시계 기본값(그날 19:00)이 입장 가능 시간이고 취소 마감 전이다.
 */
class CheckInConcurrencyTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-01T12:00:00Z");
    private static final Duration WAIT = Duration.ofSeconds(10);
    private static final int STAFF = 10;
    private static final int ROUNDS = 5;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestPayments payments;

    @Autowired
    private TestStaff staff;

    @Autowired
    private DatabaseLocks locks;

    private ExecutorService executor;
    private long alice;
    private long bada;
    private final long[] ushers = new long[STAFF];
    private long performance;
    private final long[] seat = new long[STAFF + 1];

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(STAFF + 2);
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        for (int i = 0; i < STAFF; i++) {
            ushers[i] = staff.createAllVenues("usher" + i, "안내원" + i);
        }
        long venue = performances.createVenue("동시입장홀");
        performance = performances.createPerformance("동시 입장 공연", venue, STARTS_AT, 30000);
        for (int n = 1; n <= STAFF; n++) {
            seat[n] = performances.addSeat(performance, "A", n, 1, n);
        }
    }

    @AfterEach
    void tearDown() {
        toss.reset();
        executor.shutdownNow();
    }

    @Test
    @DisplayName("R15: 같은 표를 직원 10명이 동시에 입장 처리하면 200은 하나이고 나머지는 409 ALREADY_CHECKED_IN(그 200의 시각)이며 예매의 입장 시각이 그 시각이다(5회 반복)")
    void concurrentCheckInsAdmitOnce() throws Exception {
        for (int round = 0; round < ROUNDS; round++) {
            long owner = testUsers.create("owner" + round, "owner-password", "관객" + round);
            long reservation = reserve(owner, seat[round + 1]);
            String code = staff.entryCode(reservation);
            clock.advance(Duration.ofSeconds(1));

            List<RequestBuilder> requests = new ArrayList<>();
            for (long usher : ushers) {
                requests.add(byEntryCode(usher, performance, code));
            }
            List<MvcResult> results = await(submitTogether(requests));

            List<MvcResult> admitted = results.stream().filter(result -> result.getResponse().getStatus() == 200).toList();
            assertThat(admitted).as("반복 " + round + " 200").hasSize(1);
            String checkedInAt = JsonPath.read(admitted.getFirst().getResponse().getContentAsString(), "$.checkedInAt");
            for (MvcResult result : results) {
                if (result == admitted.getFirst()) {
                    continue;
                }
                assertThat(result.getResponse().getStatus()).as("반복 " + round).isEqualTo(409);
                assertThat(HoldRequests.code(result)).isEqualTo("ALREADY_CHECKED_IN");
                assertThat((String) JsonPath.read(result.getResponse().getContentAsString(), "$.checkedInAt")).isEqualTo(checkedInAt);
            }
            assertThat(staff.checkedInAt(reservation)).isEqualTo(Timestamp.from(Instant.parse(checkedInAt)));
        }
        assertThat(staff.countCheckedIn()).isEqualTo(ROUNDS);
    }

    @Test
    @DisplayName("R15: 입장 처리는 예매 행만 잠근다(같은 결제에서 나뉜 다른 예매의 취소가 결제 행을 쥐고 토스를 기다리는 동안에도 입장 처리는 기다리지 않고 200)")
    void checkInDoesNotWaitForPaymentRow() throws Exception {
        long original = reserve(alice, seat[1], seat[2]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[2])).andReturn();
        long split = onlyReservationOf(bada);

        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> canceling = submit(cancel(bada, split));
        assertThat(pause.awaitEntered(WAIT)).as("나뉜 예매의 취소가 토스 결제 취소에서 멈춤").isTrue();
        try {
            MvcResult checkIn = submit(byEntryCode(ushers[0], performance, staff.entryCode(original))).get(WAIT.toSeconds(), TimeUnit.SECONDS);
            assertThat(checkIn.getResponse().getStatus()).isEqualTo(200);
            assertThat(canceling.isDone()).as("취소는 아직 토스에서 멈춰 있다").isFalse();
        } finally {
            pause.resume();
        }
        assertThat(canceling.get(WAIT.toSeconds(), TimeUnit.SECONDS).getResponse().getStatus()).isEqualTo(204);
        assertThat(payments.reservationStatus(split)).isEqualTo("CANCELED");
        assertThat(staff.checkedInAt(original)).isNotNull();
    }

    @ParameterizedTest(name = "환불 거절 {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("R9: 취소가 토스 결제 취소를 기다리는 동안 온 입장 처리는 기다렸다가, 환불이 승인되면 409 TICKET_CANCELED이고 거절되면 200이다")
    void checkInWaitsForCancel(boolean declined) throws Exception {
        long reservation = reserve(alice, seat[1]);
        String code = staff.entryCode(reservation);
        if (declined) {
            toss.cancels().declineNext();
        }
        FakeTossPayments.Pause pause = toss.cancels().pauseNext();
        Future<MvcResult> canceling = submit(cancel(alice, reservation));
        assertThat(pause.awaitEntered(WAIT)).as("취소가 판정을 통과해 토스 결제 취소에서 멈춤").isTrue();
        Future<MvcResult> checkIn = submit(byEntryCode(ushers[0], performance, code));
        Observed observed = locks.awaitLockWaitersOrDone(1, WAIT, checkIn);
        pause.resume();

        assertThat(observed).as("입장 처리는 취소가 쥔 예매 행을 기다린다").isEqualTo(Observed.WAITING_FOR_LOCK);
        if (declined) {
            assertThat(status(canceling)).isEqualTo(402);
            assertThat(status(checkIn)).isEqualTo(200);
            assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
            assertThat(staff.checkedInAt(reservation)).isNotNull();
        } else {
            assertThat(status(canceling)).isEqualTo(204);
            assertThat(status(checkIn)).isEqualTo(409);
            assertThat(code(checkIn)).isEqualTo("TICKET_CANCELED");
            assertThat(staff.checkedInAt(reservation)).isNull();
        }
    }

    @Test
    @DisplayName("R9: 같은 예매에 입장 처리가 먼저 행을 잡으면 뒤의 취소는 409 RESERVATION_CHECKED_IN이고 토스를 부르지 않는다")
    void cancelAfterCheckInIsRejected() throws Exception {
        long reservation = reserve(alice, seat[1]);
        toss.clearCalls();

        List<Future<MvcResult>> ordered = inLockOrder(reservation,
                byEntryCode(ushers[0], performance, staff.entryCode(reservation)), cancel(alice, reservation));

        assertThat(status(ordered.get(0))).isEqualTo(200);
        assertThat(status(ordered.get(1))).isEqualTo(409);
        assertThat(code(ordered.get(1))).isEqualTo("RESERVATION_CHECKED_IN");
        assertThat(toss.cancels().callCount()).isZero();
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
    }

    @ParameterizedTest(name = "나눠 선물 {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("R10·R14: 선물이 먼저 행을 잡으면 선물 전 입장 코드의 입장 처리는 409 TICKET_REPLACED다(통째·나눠 선물)")
    void checkInAfterGiftIsReplaced(boolean split) throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        String before = staff.entryCode(reservation);
        RequestBuilder giving = split ? giftSeats(alice, reservation, "바다", seat[2]) : gift(alice, reservation, "바다");

        List<Future<MvcResult>> ordered = inLockOrder(reservation, giving, byEntryCode(ushers[0], performance, before));

        assertThat(status(ordered.get(0))).isEqualTo(204);
        assertThat(status(ordered.get(1))).isEqualTo(409);
        assertThat(code(ordered.get(1))).isEqualTo("TICKET_REPLACED");
        assertThat(staff.countCheckedIn()).isZero();
        assertThat(staff.entryCode(reservation)).isNotEqualTo(before);
    }

    @ParameterizedTest(name = "나눠 선물 {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("R10: 입장 처리가 먼저 행을 잡으면 뒤의 선물은 409 RESERVATION_CHECKED_IN이고 예매·입장 코드는 그대로다(통째·나눠 선물)")
    void giftAfterCheckInIsRejected(boolean split) throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        String code = staff.entryCode(reservation);
        RequestBuilder giving = split ? giftSeats(alice, reservation, "바다", seat[2]) : gift(alice, reservation, "바다");

        List<Future<MvcResult>> ordered = inLockOrder(reservation, byEntryCode(ushers[0], performance, code), giving);

        assertThat(status(ordered.get(0))).isEqualTo(200);
        assertThat(status(ordered.get(1))).isEqualTo(409);
        assertThat(code(ordered.get(1))).isEqualTo("RESERVATION_CHECKED_IN");
        assertThat(staff.entryCode(reservation)).isEqualTo(code);
        assertThat(payments.reservationOwner(reservation)).isEqualTo(alice);
        assertThat(payments.countReservations()).isEqualTo(1);
    }

    /**
     * 다른 연결로 예매 행을 잠가 두고 first를 보내 행을 기다리게 한 뒤 second를 보내 기다리게 하고 잠금을 푼다. first가 먼저 행을 잡는다.
     */
    private List<Future<MvcResult>> inLockOrder(long reservationId, RequestBuilder first, RequestBuilder second) throws Exception {
        try (Connection connection = openDirectConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement lock = connection.prepareStatement("SELECT id FROM reservations WHERE id = ? FOR UPDATE")) {
                lock.setLong(1, reservationId);
                lock.executeQuery().close();
            }
            Future<MvcResult> firstResult = submit(first);
            assertThat(locks.awaitLockWaitersOrDone(1, WAIT, firstResult)).as("앞 요청이 예매 행을 기다림").isEqualTo(Observed.WAITING_FOR_LOCK);
            Future<MvcResult> secondResult = submit(second);
            assertThat(locks.awaitLockWaitersOrDone(2, WAIT, secondResult)).as("뒤 요청도 예매 행을 기다림").isEqualTo(Observed.WAITING_FOR_LOCK);
            connection.commit();
            return List.of(firstResult, secondResult);
        }
    }

    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andReturn());
    }

    private long onlyReservationOf(long userId) throws Exception {
        String body = mockMvc.perform(reservations(userId)).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$[*].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst().longValue();
    }

    private Future<MvcResult> submit(RequestBuilder request) {
        return executor.submit(() -> mockMvc.perform(request).andReturn());
    }

    private List<Future<MvcResult>> submitTogether(List<RequestBuilder> requests) throws InterruptedException {
        CountDownLatch ready = new CountDownLatch(requests.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<MvcResult>> futures = new ArrayList<>();
        for (RequestBuilder request : requests) {
            futures.add(executor.submit(() -> {
                ready.countDown();
                start.await();
                return mockMvc.perform(request).andReturn();
            }));
        }
        assertThat(ready.await(WAIT.toSeconds(), TimeUnit.SECONDS)).as("모든 요청 스레드가 준비됨").isTrue();
        start.countDown();
        return futures;
    }

    private static List<MvcResult> await(List<Future<MvcResult>> futures) throws Exception {
        List<MvcResult> results = new ArrayList<>();
        for (Future<MvcResult> future : futures) {
            results.add(future.get(WAIT.toSeconds(), TimeUnit.SECONDS));
        }
        return results;
    }

    private static int status(Future<MvcResult> future) throws Exception {
        return future.get(WAIT.toSeconds(), TimeUnit.SECONDS).getResponse().getStatus();
    }

    private static String code(Future<MvcResult> future) throws Exception {
        return HoldRequests.code(future.get(WAIT.toSeconds(), TimeUnit.SECONDS));
    }
}
