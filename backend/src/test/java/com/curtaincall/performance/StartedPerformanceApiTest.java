package com.curtaincall.performance;

import static com.curtaincall.support.HoldRequests.getHold;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.HoldRequests.release;
import static com.curtaincall.support.PaymentRequests.reservations;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.ReservationRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * R7: 현재 시각이 공연 startsAt과 같거나 이후면 시작한 공연이다. 공연 목록(spec 6.2)에 나오지 않고, 공연 상세와 좌석(6.3)·선점(6.4)·결제(6.7)는
 * {@code 409 PERFORMANCE_STARTED}다. 선점 조회(6.5)·해제(6.6)와 내 예매(6.8)·예매 상세(6.14)는 그대로다. 시작한 공연의 예매 취소(6.13)도
 * {@code 409 PERFORMANCE_STARTED}다(R9의 마감보다 먼저). 시작한 공연의 예매 선물(6.15, R10)도 {@code 409 PERFORMANCE_STARTED}다(REGIFT_NOT_ALLOWED보다 먼저).
 *
 * <p>경계값은 시작 1초 전(된다)과 시작 시각(거절)이다. 오류 검사 순서는 404 다음, 다른 409 앞이다(결정 0231): 선점은 404 → R7 → 4석 한도 → 좌석,
 * 결제는 저장된 응답(멱등 키) → 404 → R7 → 만료 → 결제 거절. 테스트 데이터는 테스트마다 직접 만들고, 시각은 테스트 시계로 옮긴다.
 */
class StartedPerformanceApiTest extends IntegrationTest {

    /** 시계의 기본 시각(2026-12-01T10:00:00Z)보다 뒤다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Instant ONE_SECOND_BEFORE = STARTS_AT.minusSeconds(1);
    private static final int PRICE = 30000;
    /** R3: 선점은 5분간 유효하다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration VALIDITY = Duration.ofMinutes(5);

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    private long alice;
    private long bob;
    private long venue;
    private long performance;
    private long a1;
    private long a2;
    private long a3;
    private long a4;
    private long a5;

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bob = testUsers.create("bob", "bob-password", "Bob");
        venue = performances.createVenue("시작홀");
        performance = performances.createPerformance("시작 공연", venue, STARTS_AT, PRICE);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
        a4 = performances.addSeat(performance, "A", 4, 1, 4);
        a5 = performances.addSeat(performance, "A", 5, 1, 5);
    }

    // ---- 공연 목록(spec 6.2) ----

    @Test
    @DisplayName("R7: 시작 1초 전에는 공연 목록에 나온다")
    void listShowsPerformanceOneSecondBeforeStart() throws Exception {
        clock.setInstant(ONE_SECOND_BEFORE);

        mockMvc.perform(get("/api/performances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(performance))));
    }

    @Test
    @DisplayName("R7: 시작 시각과 같으면 공연 목록에 나오지 않고, 아직 시작하지 않은 공연만 시작 시각 순서대로 나온다")
    void listHidesPerformanceAtStart() throws Exception {
        long later = performances.createPerformance("늦은 공연", venue, STARTS_AT.plusSeconds(1), PRICE);
        performances.createPerformance("이른 공연", venue, STARTS_AT.minusSeconds(60), PRICE);
        long latest = performances.createPerformance("가장 늦은 공연", venue, STARTS_AT.plus(Duration.ofDays(1)), PRICE);
        clock.setInstant(STARTS_AT);

        mockMvc.perform(get("/api/performances"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(later), asInt(latest))));
    }

    @Test
    @DisplayName("R7: 모든 공연이 시작했으면 공연 목록은 빈 목록이다")
    void listIsEmptyWhenEveryPerformanceStarted() throws Exception {
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(30)));

        mockMvc.perform(get("/api/performances"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    // ---- 공연 상세와 좌석(spec 6.3) ----

    @Test
    @DisplayName("R7: 시작 1초 전에는 공연 상세와 좌석을 200으로 준다")
    void detailIsOkOneSecondBeforeStart() throws Exception {
        clock.setInstant(ONE_SECOND_BEFORE);

        mockMvc.perform(get("/api/performances/{performanceId}", performance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(performance))
                .andExpect(jsonPath("$.seats", hasSize(5)));
    }

    @ParameterizedTest(name = "시작 시각 + {0}초")
    @ValueSource(longs = {0, 1, 86_400})
    @DisplayName("R7: 시작 시각과 같거나 이후면 공연 상세와 좌석은 409 PERFORMANCE_STARTED다(좌석을 주지 않는다)")
    void detailIsRejectedAtOrAfterStart(long secondsAfterStart) throws Exception {
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        expectProblem(mockMvc.perform(get("/api/performances/{performanceId}", performance)), 409, "PERFORMANCE_STARTED")
                .andExpect(jsonPath("$.seats").doesNotExist());
    }

    @Test
    @DisplayName("R7: 없는 공연은 시작 시각과 상관없이 404 NOT_FOUND다(404가 먼저)")
    void missingPerformanceIsNotFoundEvenLater() throws Exception {
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));

        expectProblem(mockMvc.perform(get("/api/performances/{performanceId}", performance + 1000)), 404, "NOT_FOUND");
    }

    // ---- 선점(spec 6.4) ----

    @Test
    @DisplayName("R7: 시작 1초 전에는 선점할 수 있다(201)")
    void holdSucceedsOneSecondBeforeStart() throws Exception {
        clock.setInstant(ONE_SECOND_BEFORE);

        long hold = createHold(alice, a1, a2);

        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
        assertThat(holds.seatHoldId(a1)).isEqualTo(hold);
    }

    @ParameterizedTest(name = "시작 시각 + {0}초")
    @ValueSource(longs = {0, 1, 86_400})
    @DisplayName("R7: 시작 시각과 같거나 이후면 선점은 409 PERFORMANCE_STARTED이고 어떤 좌석도 선점되지 않는다")
    void holdIsRejectedAtOrAfterStart(long secondsAfterStart) throws Exception {
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        expectProblem(mockMvc.perform(hold(alice, performance, a1, a2)), 409, "PERFORMANCE_STARTED");

        assertThat(holds.countHolds()).isZero();
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
        assertThat(holds.seatHoldId(a1)).isNull();
    }

    @Test
    @DisplayName("R7: 시작한 공연이어도 그 공연의 좌석이 아닌 것이 있으면 404 NOT_FOUND다(404가 R7보다 먼저)")
    void holdChecksSeatsBelongToPerformanceBeforeStart() throws Exception {
        long other = performances.createPerformance("다른 회차", venue, STARTS_AT.plus(Duration.ofDays(1)), PRICE);
        long otherSeat = performances.addSeat(other, "A", 1, 1, 1);
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(hold(alice, performance, a1, otherSeat)), 404, "NOT_FOUND");
    }

    @Test
    @DisplayName("R7: 시작한 공연에 4석 한도를 넘는 선점을 요청하면 HOLD_LIMIT_EXCEEDED가 아니라 409 PERFORMANCE_STARTED다(R7이 R2보다 먼저)")
    void startedPerformanceIsCheckedBeforeHoldLimit() throws Exception {
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(hold(alice, performance, a1, a2, a3, a4, a5)), 409, "PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("R7: 시작 전에 다른 사용자가 선점한 좌석을 시작한 뒤 선점하면 SEAT_ALREADY_HELD가 아니라 409 PERFORMANCE_STARTED다(R7이 R1보다 먼저)")
    void startedPerformanceIsCheckedBeforeSeatAvailability() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(60));
        long bobs = createHold(bob, a1);
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(hold(alice, performance, a1)), 409, "PERFORMANCE_STARTED");

        assertThat(holds.seatHoldId(a1)).isEqualTo(bobs);
        assertThat(holds.countHolds()).isEqualTo(1);
    }

    // ---- 결제(spec 6.7): 결제 준비와 결제 승인 ----

    @Test
    @DisplayName("R7: 시작 전에 만든 선점은 시작 1초 전에 준비하고 승인할 수 있다(201)")
    void paymentSucceedsOneSecondBeforeStart() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long hold = createHold(alice, a1, a2);
        clock.setInstant(ONE_SECOND_BEFORE);

        prepareAndConfirm(alice, hold)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reservation.performance.id").value(performance));

        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
        assertThat(holds.seatStatus(a1)).isEqualTo("SOLD");
    }

    @ParameterizedTest(name = "시작 시각 + {0}초")
    @ValueSource(longs = {0, 1})
    @DisplayName("R7: 유효한 선점이어도 공연이 시작했으면 결제 준비는 409 PERFORMANCE_STARTED이고 결제 행을 만들지 않는다")
    void prepareIsRejectedAtOrAfterStart(long secondsAfterStart) throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long hold = createHold(alice, a1, a2);
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        expectProblem(mockMvc.perform(PaymentRequests.prepare(alice, hold)), 409, "PERFORMANCE_STARTED");

        assertThat(payments.countPayments()).isZero();
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
    }

    @ParameterizedTest(name = "시작 시각 + {0}초")
    @ValueSource(longs = {0, 1})
    @DisplayName("R7: 결제창에서 돌아온 승인이 공연 시작 시각과 같거나 뒤면 409 PERFORMANCE_STARTED이고 토스 승인(가짜 토스)을 부르지 않으며 선점·좌석은 그대로다")
    void confirmIsRejectedAtOrAfterStart(long secondsAfterStart) throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long hold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, hold);
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        expectProblem(mockMvc.perform(PaymentRequests.confirm(order)), 409, "PERFORMANCE_STARTED");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.countReservations()).isZero();
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
        assertThat(holds.seatStatus(a1)).isEqualTo("HELD");
        assertThat(holds.seatHoldId(a2)).isEqualTo(hold);
        // 처리한 승인의 409는 그 주문의 결제 행에 저장한다(spec 6.7.1).
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", 409);
        assertThat((String) payments.paymentOfOrder(order.orderId()).get("response_body")).contains("PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("R7: 공연이 시작한 뒤 같은 주문 번호로 다시 승인을 요청해도 저장한 409 PERFORMANCE_STARTED를 그대로 돌려준다(R5)")
    void storedPerformanceStartedIsReturnedForSameOrder() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);
        clock.setInstant(STARTS_AT);
        String first = mockMvc.perform(PaymentRequests.confirm(order))
                .andExpect(status().isConflict())
                .andReturn().getResponse().getContentAsString();
        clock.advance(Duration.ofHours(1));

        String again = expectProblem(mockMvc.perform(PaymentRequests.confirm(order)), 409, "PERFORMANCE_STARTED")
                .andReturn().getResponse().getContentAsString();

        assertThat(again).isEqualTo(first);
        assertThat(toss.confirms().callCount()).isZero();
    }

    @Test
    @DisplayName("R7: 공연이 시작하기 전에 같은 주문에 저장한 응답(402)이 있으면 시작한 뒤에도 그 응답을 돌려준다(저장된 응답이 R7보다 먼저)")
    void storedResponseBeforeStartWinsOverStartedPerformance() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);
        toss.confirms().declineNext();
        mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isPaymentRequired());
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(PaymentRequests.confirm(order)), 402, "PAYMENT_FAILED");

        assertThat(toss.confirms().callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("R7: 공연이 시작한 뒤 다른 사용자의 선점을 준비하면 404 NOT_FOUND다(404가 R7보다 먼저)")
    void prepareChecksHoldOwnerBeforeStart() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long bobs = createHold(bob, a1);
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(PaymentRequests.prepare(alice, bobs)), 404, "NOT_FOUND");
    }

    @Test
    @DisplayName("R7: 선점이 만료되고 공연도 시작했으면 승인은 HOLD_EXPIRED가 아니라 409 PERFORMANCE_STARTED다(R7이 R4보다 먼저)")
    void startedPerformanceIsCheckedBeforeHoldExpiry() throws Exception {
        // 19:00 공연을 18:56에 선점(만료 19:01)하고 결제창을 연 뒤 19:02에 돌아오는 상황과 같다.
        clock.setInstant(STARTS_AT.minus(Duration.ofMinutes(4)));
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);
        clock.setInstant(STARTS_AT.plus(Duration.ofMinutes(2)));
        assertThat(STARTS_AT.minus(Duration.ofMinutes(4)).plus(VALIDITY)).isBefore(clock.instant());

        expectProblem(mockMvc.perform(PaymentRequests.confirm(order)), 409, "PERFORMANCE_STARTED");

        assertThat(toss.confirms().callCount()).isZero();
    }

    @Test
    @DisplayName("R7: 공연이 시작했으면 토스가 거절할 차례여도 402가 아니라 409 PERFORMANCE_STARTED다(토스 승인을 부르지 않는다)")
    void startedPerformanceIsCheckedBeforeGateway() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(120));
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);
        toss.confirms().declineNext();
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(PaymentRequests.confirm(order)), 409, "PERFORMANCE_STARTED");

        assertThat(toss.confirms().callCount()).isZero();
    }

    // ---- 그대로인 요청: 선점 조회(6.5)·해제(6.6), 내 예매(6.8) ----

    @Test
    @DisplayName("R7: 공연이 시작해도 내 선점 조회는 200이고 공연 정보를 그대로 담는다")
    void holdQueryIsUnchangedAfterStart() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(60));
        long hold = createHold(alice, a1);
        clock.setInstant(STARTS_AT);

        mockMvc.perform(getHold(alice, hold))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.performance.id").value(performance))
                .andExpect(jsonPath("$.performance.startsAt").value("2026-12-20T10:00:00Z"));
    }

    @Test
    @DisplayName("R7: 공연이 시작해도 내 선점 해제는 204이고 좌석을 되돌린다(결정 0232)")
    void holdReleaseIsUnchangedAfterStart() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(60));
        long hold = createHold(alice, a1, a2);
        clock.setInstant(STARTS_AT);

        mockMvc.perform(release(alice, hold)).andExpect(status().isNoContent());

        assertThat(holds.holdStatus(hold)).isEqualTo("RELEASED");
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
        assertThat(holds.seatHoldId(a2)).isNull();
    }

    @Test
    @DisplayName("R7: 공연이 시작해도 내 예매는 그 공연의 예매를 공연 정보와 함께 준다")
    void reservationsAreUnchangedAfterStart() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(60));
        long hold = createHold(alice, a1);
        prepareAndConfirm(alice, hold).andExpect(status().isCreated());
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));

        mockMvc.perform(reservations(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].performance.id").value(performance))
                .andExpect(jsonPath("$[0].seats[*].id", contains(asInt(a1))));
    }

    // ---- 내 예매 상세(spec 6.14)와 예매 취소(spec 6.13) ----

    @Test
    @DisplayName("R7: 공연이 시작해도 내 예매 상세는 200이고 공연 정보와 seatMap을 그대로 담으며 cancellation은 CLOSED다")
    void reservationDetailIsUnchangedAfterStart() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(3600));
        long reservation = reserve(alice, a1, a2);
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));

        mockMvc.perform(ReservationRequests.detail(alice, reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reservation))
                .andExpect(jsonPath("$.performance.id").value(performance))
                .andExpect(jsonPath("$.performance.title").value("시작 공연"))
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(a1), asInt(a2))))
                .andExpect(jsonPath("$.seatMap[*].id", contains(asInt(a1), asInt(a2), asInt(a3), asInt(a4), asInt(a5))))
                .andExpect(jsonPath("$.cancellation").value("CLOSED"));
    }

    @ParameterizedTest(name = "시작 시각 + {0}초")
    @ValueSource(longs = {0, 1, 86400})
    @DisplayName("R7: 공연이 시작했으면(0초, 1초, 하루) 예매 취소는 409 PERFORMANCE_STARTED이고, 토스 결제 취소를 부르지 않으며 예매·좌석·결제는 그대로다"
            + "(시작 1초 전은 R9의 CANCEL_DEADLINE_PASSED)")
    void cancelIsRejectedAtOrAfterStart(long secondsAfterStart) throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(3600));
        long reservation = reserve(alice, a1, a2);
        clock.setInstant(ONE_SECOND_BEFORE);
        expectProblem(mockMvc.perform(ReservationRequests.cancel(alice, reservation)), 409, "CANCEL_DEADLINE_PASSED");
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        expectProblem(mockMvc.perform(ReservationRequests.cancel(alice, reservation)), 409, "PERFORMANCE_STARTED");

        assertThat(toss.cancels().callCount()).isZero();
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("SUCCEEDED");
        assertThat(holds.seatStatus(a1)).isEqualTo("SOLD");
        assertThat(holds.seatStatus(a2)).isEqualTo("SOLD");
        mockMvc.perform(reservations(alice)).andExpect(jsonPath("$[*].id", contains(asInt(reservation))));
    }

    // ---- 예매 선물(spec 6.15, R10) ----

    @ParameterizedTest(name = "시작 시각 + {0}초")
    @ValueSource(longs = {0, 1, 86400})
    @DisplayName("R7: 공연이 시작했으면(0초, 1초, 하루) 예매 선물은 409 PERFORMANCE_STARTED이고 예매는 보낸 사람의 것 그대로다(시작 1초 전은 204)")
    void giftIsRejectedAtOrAfterStart(long secondsAfterStart) throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(3600));
        long rejected = reserve(alice, a1, a2);
        long allowed = reserve(alice, a3);
        clock.setInstant(ONE_SECOND_BEFORE);
        mockMvc.perform(ReservationRequests.gift(alice, allowed, "Bob")).andExpect(status().isNoContent());
        clock.setInstant(STARTS_AT.plusSeconds(secondsAfterStart));

        expectProblem(mockMvc.perform(ReservationRequests.gift(alice, rejected, "Bob")), 409, "PERFORMANCE_STARTED");

        assertThat(payments.reservationOwner(rejected)).isEqualTo(alice);
        assertThat(payments.reservationGiftedBy(rejected)).isNull();
        assertThat(payments.reservationOwner(allowed)).isEqualTo(bob);
        mockMvc.perform(reservations(alice)).andExpect(jsonPath("$[*].id", contains(asInt(rejected))));
        mockMvc.perform(reservations(bob)).andExpect(jsonPath("$[*].id", contains(asInt(allowed))));
    }

    @Test
    @DisplayName("R7: 시작한 공연의 선물받은 예매를 받는 사람이 선물하면 REGIFT_NOT_ALLOWED가 아니라 409 PERFORMANCE_STARTED다(R7이 먼저)")
    void startedBeforeRegift() throws Exception {
        clock.setInstant(STARTS_AT.minusSeconds(3600));
        long reservation = reserve(alice, a1, a2);
        mockMvc.perform(ReservationRequests.gift(alice, reservation, "Bob")).andExpect(status().isNoContent());
        clock.setInstant(ONE_SECOND_BEFORE);
        expectProblem(mockMvc.perform(ReservationRequests.gift(bob, reservation, "Alice")), 409, "REGIFT_NOT_ALLOWED");
        clock.setInstant(STARTS_AT);

        expectProblem(mockMvc.perform(ReservationRequests.gift(bob, reservation, "Alice")), 409, "PERFORMANCE_STARTED");

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertThat(payments.reservationGiftedBy(reservation)).isEqualTo(alice);
    }

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long... seatIds) throws Exception {
        long hold = createHold(userId, seatIds);
        return PaymentRequests.reservationId(prepareAndConfirm(userId, hold).andExpect(status().isCreated()).andReturn());
    }

    private long createHold(long userId, long... seatIds) throws Exception {
        MvcResult result = mockMvc.perform(hold(userId, performance, seatIds)).andReturn();
        assertThat(result.getResponse().getStatus()).as("준비 선점").isEqualTo(201);
        return holdId(result);
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result
                .andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code))
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    /** JsonPath는 작은 정수를 Integer로 읽는다. 테스트 데이터의 id는 작으므로 int로 바꿔 비교한다. */
    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
