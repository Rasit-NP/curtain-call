package com.curtaincall.queue;

import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.HoldRequests.holdWithoutAdmission;
import static com.curtaincall.support.QueueRequests.check;
import static com.curtaincall.support.QueueRequests.enter;
import static com.curtaincall.support.QueueRequests.leave;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.QueueRequests;
import com.curtaincall.support.ReservationRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPerformances;

/**
 * R13(입장한 사용자만 선점, 입장 5분)과 선점·결제에서 본 대기열(spec 2.6 '기존 규칙과의 관계', 6.4, 6.7). 입장은 줄 서기 API로 하고
 * 선점은 입장시키지 않는 요청({@link HoldRequests#holdWithoutAdmission})으로 보낸다. 거절된 선점은 응답과 함께 DB 최종 상태(선점 행, 좌석)로
 * "어떤 좌석도 선점되지 않았음"을 확인한다. 입장 확인과 DB 잠금의 순서는 {@code QueueConcurrencyTest}, Redis 응답 없음은 {@code QueueRedisOutageTest}가 본다.
 */
class AdmissionHoldApiTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final int PRICE = 30000;
    private static final Duration ADMISSION = Duration.ofMinutes(5);
    private static final Duration ONE_MS = Duration.ofMillis(1);

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    private long performance;
    private long alice;
    private long bob;
    private long carol;
    private long dave;
    private long a1;
    private long a2;
    private long a3;
    private long a4;
    private long a5;

    @BeforeEach
    void createPerformanceAndUsers() {
        long venue = performances.createVenue("입장관");
        long work = performances.createWork("입장 작품", null, 2);
        performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, PRICE);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
        a4 = performances.addSeat(performance, "A", 4, 1, 4);
        a5 = performances.addSeat(performance, "A", 5, 1, 5);
        alice = testUsers.create("admit-alice", "alice-password", "앨리스");
        bob = testUsers.create("admit-bob", "bob-password", "밥이");
        carol = testUsers.create("admit-carol", "carol-password", "캐럴");
        dave = testUsers.create("admit-dave", "dave-password", "데이브");
    }

    @Test
    @DisplayName("R13: 입장한 사용자는 선점할 수 있다(201). 선점에 성공해도 입장은 그대로다")
    void admittedUserCanHold() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");

        long hold = createHold(alice, a1, a2);

        assertThat(holds.seatIdsOf(hold)).containsExactly(a1, a2);
        expectQueue(check(alice, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R13: 줄을 서지 않은 사용자, 기다리는 중인 사용자, 나간 사용자의 선점은 409 ADMISSION_REQUIRED이고 좌석이 잡히지 않는다")
    void notAdmittedUsersCannotHold() throws Exception {
        expectRejected(alice, "ADMISSION_REQUIRED");

        expectQueue(enter(bob, performance), "ADMITTED 0");
        expectQueue(enter(carol, performance), "ADMITTED 0");
        expectQueue(enter(alice, performance), "WAITING 0");
        expectRejected(alice, "ADMISSION_REQUIRED");

        mockMvc.perform(leave(bob, performance)).andExpect(status().isNoContent());
        expectRejected(bob, "ADMISSION_REQUIRED");
        // 다른 공연에 입장해 있어도 이 공연은 입장하지 않은 것이다.
        long other = performances.createPerformance("다른 공연", performances.createVenue("다른관"), STARTS_AT, PRICE);
        expectQueue(enter(dave, other), "ADMITTED 0");
        expectRejected(dave, "ADMISSION_REQUIRED");
        // 입장한 사람은 된다(앞 거절이 자리를 바꾸지 않았다).
        expectQueue(check(alice, performance), "ADMITTED 0");
        createHold(alice, a1);
    }

    @Test
    @DisplayName("R13: 입장 만료 시각 1ms 전의 선점은 201이고, 같은 시각의 선점은 409 ADMISSION_EXPIRED다")
    void admissionExpiryBoundary() throws Exception {
        Instant admittedAt = clock.instant();
        expectQueue(enter(alice, performance), "ADMITTED 0");

        clock.setInstant(admittedAt.plus(ADMISSION).minus(ONE_MS));
        createHold(alice, a1);

        clock.setInstant(admittedAt.plus(ADMISSION));
        expectRejected(alice, "ADMISSION_EXPIRED");
        clock.advance(Duration.ofHours(1));
        expectRejected(alice, "ADMISSION_EXPIRED");
        assertThat(holds.heldSeatIds(performance)).containsExactly(a1);
    }

    @Test
    @DisplayName("R13: 입장이 끝난 사용자가 다시 줄을 서거나 나가면 끝난 입장 기록이 지워져, 그 뒤 기다리는 중의 선점은 409 ADMISSION_REQUIRED다")
    void endedRecordIsClearedByEnterOrLeave() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        expectQueue(enter(bob, performance), "ADMITTED 0");
        clock.advance(ADMISSION);
        expectRejected(alice, "ADMISSION_EXPIRED");
        expectRejected(bob, "ADMISSION_EXPIRED");

        // 캐럴·데이브가 입장해 자리가 찬 뒤 앨리스가 다시 줄을 서면 기다린다. 끝난 입장 기록이 지워져 ADMISSION_REQUIRED다.
        expectQueue(enter(carol, performance), "ADMITTED 0");
        expectQueue(enter(dave, performance), "ADMITTED 0");
        expectQueue(enter(alice, performance), "WAITING 0");
        expectRejected(alice, "ADMISSION_REQUIRED");

        mockMvc.perform(leave(bob, performance)).andExpect(status().isNoContent());
        expectRejected(bob, "ADMISSION_REQUIRED");
    }

    @Test
    @DisplayName("R13: 오류 순서: 시작한 공연은 입장 확인보다 먼저(PERFORMANCE_STARTED), 입장 확인은 4석 한도·좌석 확인보다 먼저다(입장하지 않고 5석을 요청하면 ADMISSION_REQUIRED, 입장하지 않고 잡힌 좌석을 요청해도 ADMISSION_REQUIRED)")
    void errorOrder() throws Exception {
        expectQueue(enter(bob, performance), "ADMITTED 0");
        createHold(bob, a5);
        long foreign = performances.addSeat(performances.createPerformance("남의 공연", performances.createVenue("남의관"), STARTS_AT, PRICE), "A", 1, 1, 1);

        // 404(남의 좌석)가 입장 확인보다 먼저
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance, a1, foreign)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance + 1000, a1)), 404, "NOT_FOUND");
        // 입장 확인이 4석 한도·잡힌 좌석보다 먼저
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance, a1, a2, a3, a4, a5)), 409, "ADMISSION_REQUIRED");
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance, a5)), 409, "ADMISSION_REQUIRED");

        // 시작한 공연은 입장했어도, 입장하지 않았어도 409 PERFORMANCE_STARTED(R7이 입장 확인보다 먼저)
        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance, a1)), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(holdWithoutAdmission(bob, performance, a1)), 409, "PERFORMANCE_STARTED");

        assertThat(holds.countHolds()).isEqualTo(1);
        assertThat(holds.heldSeatIds(performance)).containsExactly(a5);
    }

    @Test
    @DisplayName("R7: 시작한 공연의 선점은 입장해 있어도 409 PERFORMANCE_STARTED다(시작 1ms 전에 입장 확인을 통과하면 201)")
    void startedPerformanceRejectsAdmittedUser() throws Exception {
        clock.setInstant(STARTS_AT.minus(Duration.ofMinutes(1)));
        expectQueue(enter(alice, performance), "ADMITTED 0");
        clock.setInstant(STARTS_AT.minus(ONE_MS));
        createHold(alice, a1);
        clock.setInstant(STARTS_AT);
        expectRejected(alice, "PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("R2: 입장해 있어도 보유 좌석 수 + 요청 좌석 수가 4를 넘으면 409 HOLD_LIMIT_EXCEEDED이고, 같은 입장 안에서 4석까지는 여러 번 선점할 수 있다")
    void holdLimitIsSeparateFromAdmission() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        createHold(alice, a1);
        createHold(alice, a2, a3);
        createHold(alice, a4);
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance, a5)), 409, "HOLD_LIMIT_EXCEEDED");
        expectQueue(check(alice, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R2: 결제 승인으로 입장을 반납해도 예매 좌석은 보유 좌석 수에 들어, 다시 줄 서 입장한 뒤의 선점도 4석 한도를 따른다")
    void reservedSeatsCountAfterReenter() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        prepareAndConfirm(alice, createHold(alice, a1, a2, a3)).andExpect(status().isCreated());
        expectNotInLine(alice);

        expectQueue(enter(alice, performance), "ADMITTED 0");
        expectProblem(mockMvc.perform(holdWithoutAdmission(alice, performance, a4, a5)), 409, "HOLD_LIMIT_EXCEEDED");
        createHold(alice, a4);
    }

    @Test
    @DisplayName("R3: 선점 5분과 입장 5분은 따로 센다: 18:00 입장·18:03 선점이면 입장이 끝난 18:05 뒤에도 선점은 18:08 전까지 유효하고(선점 조회 ACTIVE), 18:08에 만료된다")
    void holdAndAdmissionExpireSeparately() throws Exception {
        Instant t0 = clock.instant();
        expectQueue(enter(alice, performance), "ADMITTED 0");
        clock.setInstant(t0.plus(Duration.ofMinutes(3)));
        long hold = createHold(alice, a1);

        clock.setInstant(t0.plus(Duration.ofMinutes(6)));
        expectRejected(alice, "ADMISSION_EXPIRED");
        mockMvc.perform(HoldRequests.getHold(alice, hold)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        clock.setInstant(t0.plus(Duration.ofMinutes(8)).minus(ONE_MS));
        mockMvc.perform(HoldRequests.getHold(alice, hold)).andExpect(jsonPath("$.status").value("ACTIVE"));
        clock.setInstant(t0.plus(Duration.ofMinutes(8)));
        mockMvc.perform(HoldRequests.getHold(alice, hold)).andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    @Test
    @DisplayName("R4: 입장이 끝난 뒤에도 유효한 선점으로 결제 준비·승인을 할 수 있다(18:00 입장, 18:03 선점, 18:06 승인 201)")
    void paymentAfterAdmissionEnded() throws Exception {
        Instant t0 = clock.instant();
        expectQueue(enter(alice, performance), "ADMITTED 0");
        clock.setInstant(t0.plus(Duration.ofMinutes(3)));
        long hold = createHold(alice, a1, a2);

        clock.setInstant(t0.plus(Duration.ofMinutes(6)));
        prepareAndConfirm(alice, hold).andExpect(status().isCreated());
        assertThat(holds.seatStatus(a1)).isEqualTo("SOLD");
    }

    @Test
    @DisplayName("R4: 입장해 있어도 만료된 선점으로 결제하면 409 HOLD_EXPIRED다(입장은 결제를 살리지 않는다)")
    void admissionDoesNotReviveExpiredHold() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);
        clock.advance(ADMISSION);
        expectQueue(enter(alice, performance), "ADMITTED 0");

        expectProblem(mockMvc.perform(PaymentRequests.confirm(order)), 409, "HOLD_EXPIRED");
        expectProblem(mockMvc.perform(PaymentRequests.prepare(alice, hold)), 409, "HOLD_EXPIRED");
    }

    @Test
    @DisplayName("R13: 결제 준비·승인, 예매 취소·선물은 입장을 확인하지 않는다(입장하지 않은 사용자도 된다)")
    void paymentCancelAndGiftDoNotNeedAdmission() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        long first = createHold(alice, a1);
        long second = createHold(alice, a2);
        mockMvc.perform(leave(alice, performance)).andExpect(status().isNoContent());

        MvcResult paid = prepareAndConfirm(alice, first).andExpect(status().isCreated()).andReturn();
        MvcResult paidAgain = prepareAndConfirm(alice, second).andExpect(status().isCreated()).andReturn();

        mockMvc.perform(ReservationRequests.cancel(alice, PaymentRequests.reservationId(paid))).andExpect(status().isNoContent());
        mockMvc.perform(ReservationRequests.gift(alice, PaymentRequests.reservationId(paidAgain), "밥이")).andExpect(status().isNoContent());
        expectRejected(alice, "ADMISSION_REQUIRED");
    }

    @Test
    @DisplayName("R13: 나눠 선물과 좌석 목록(seatIds)을 담은 예매 취소도 입장을 확인하지 않는다(입장하지 않은 사용자도 된다, #166)")
    void splitGiftAndCancelWithSeatsDoNotNeedAdmission() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        long held = createHold(alice, a1, a2, a3);
        MvcResult paid = prepareAndConfirm(alice, held).andExpect(status().isCreated()).andReturn();
        long reservation = PaymentRequests.reservationId(paid);
        expectNotInLine(alice);

        mockMvc.perform(ReservationRequests.giftSeats(alice, reservation, "밥이", a3)).andExpect(status().isNoContent());
        mockMvc.perform(ReservationRequests.cancelSeats(alice, reservation, a1, a2)).andExpect(status().isNoContent());
        expectRejected(alice, "ADMISSION_REQUIRED");
    }

    @Test
    @DisplayName("R12: 입장한 A의 결제가 승인(201)되면 입장이 반납되고 C의 다음 순서 확인이 ADMITTED, D의 ahead가 0이다")
    void paymentReleasesAdmission() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        expectQueue(enter(bob, performance), "ADMITTED 0");
        expectQueue(enter(carol, performance), "WAITING 0");
        expectQueue(enter(dave, performance), "WAITING 1");

        prepareAndConfirm(alice, createHold(alice, a1)).andExpect(status().isCreated());

        expectNotInLine(alice);
        expectQueue(check(carol, performance), "ADMITTED 0");
        expectQueue(check(dave, performance), "WAITING 0");
        expectQueue(check(bob, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R12: 결제 승인 뒤 반납이 예상하지 못한 오류로 끝나도 결제 응답은 201이고 예매가 남는다(입장은 5분 뒤 끝난다)")
    void unexpectedReleaseFailureKeepsPayment() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        long hold = createHold(alice, a1);
        queueStore.failNextRelease(new IllegalStateException("대기열 스크립트의 결과가 맞지 않는다"));

        MvcResult paid = prepareAndConfirm(alice, hold).andExpect(status().isCreated()).andReturn();

        mockMvc.perform(ReservationRequests.detail(alice, PaymentRequests.reservationId(paid))).andExpect(status().isOk());
        expectQueue(check(alice, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R12: 결제 승인이 거절(402)·거부(409)되면 입장을 반납하지 않는다")
    void failedPaymentKeepsAdmission() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        long hold = createHold(alice, a1);
        toss.confirms().declineNext();
        prepareAndConfirm(alice, hold).andExpect(status().isPaymentRequired());
        expectQueue(check(alice, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R12: 결제 승인의 저장한 응답을 다시 받으면(6.7.1) 입장을 반납하지 않는다")
    void replayedPaymentDoesNotRelease() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        Order order = prepareOrder(alice, createHold(alice, a1));
        mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated());
        expectNotInLine(alice);

        // 다시 줄 서 입장한 뒤 같은 주문 번호로 다시 보내면 저장한 201을 받지만 새 입장은 그대로다.
        expectQueue(enter(alice, performance), "ADMITTED 0");
        mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated());
        expectQueue(check(alice, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R12: 입장이 끝난 뒤의 결제 승인은 다시 선 줄을 건드리지 않는다(기다리는 자리는 그대로)")
    void paymentAfterAdmissionEndedKeepsWaitingPlace() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        expectQueue(enter(bob, performance), "ADMITTED 0");
        clock.advance(Duration.ofMinutes(4));
        long hold = createHold(alice, a1);
        expectQueue(enter(carol, performance), "WAITING 0");
        clock.advance(Duration.ofMinutes(1));
        // 앨리스·밥의 입장이 끝나 캐럴이 입장하고, 데이브도 입장한다. 앨리스는 다시 줄을 서 기다린다.
        expectQueue(enter(dave, performance), "ADMITTED 0");
        expectQueue(enter(alice, performance), "WAITING 0");

        prepareAndConfirm(alice, hold).andExpect(status().isCreated());
        expectQueue(check(alice, performance), "WAITING 0");
        expectQueue(check(carol, performance), "ADMITTED 0");
    }

    @Test
    @DisplayName("R11: 입장하지 않은 사용자(기다리는 중, 줄에 없음)도 공연 상세를 조회할 수 있다")
    void detailWithoutAdmission() throws Exception {
        expectQueue(enter(alice, performance), "ADMITTED 0");
        expectQueue(enter(bob, performance), "ADMITTED 0");
        expectQueue(enter(carol, performance), "WAITING 0");
        mockMvc.perform(get("/api/performances/{id}", performance).with(com.curtaincall.support.AuthRequests.asUser(carol)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/performances/{id}", performance)).andExpect(status().isOk());
    }

    private long createHold(long userId, long... seatIds) throws Exception {
        return holdId(mockMvc.perform(holdWithoutAdmission(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
    }

    private void expectRejected(long userId, String code) throws Exception {
        int before = holds.countHolds();
        java.util.List<Long> held = holds.heldSeatIds(performance);
        expectProblem(mockMvc.perform(holdWithoutAdmission(userId, performance, a1)), 409, code);
        assertThat(holds.countHolds()).isEqualTo(before);
        assertThat(holds.heldSeatIds(performance)).isEqualTo(held);
    }

    private void expectQueue(MockHttpServletRequestBuilder request, String expected) throws Exception {
        assertThat(QueueRequests.status(mockMvc.perform(request).andExpect(status().isOk()).andReturn())).isEqualTo(expected);
    }

    private void expectNotInLine(long userId) throws Exception {
        expectProblem(mockMvc.perform(check(userId, performance)), 404, "NOT_FOUND");
    }

    private static void expectProblem(ResultActions actions, int status, String code) throws Exception {
        actions.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
