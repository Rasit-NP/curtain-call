package com.curtaincall.payment.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.prepare;
import static com.curtaincall.support.PaymentRequests.prepareWithBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 결제 준비 API({@code POST /api/payments}, spec 6.7)와 R4·R6·R7. 결제 준비는 토스를 부르지 않고 잠그지 않으며, 선점·공연을 확인한 뒤 주문 번호와 금액을
 * 결제 행(READY)에 저장한다. 오류면 결제 행을 만들지 않는다.
 */
class PaymentPrepareApiTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final int PRICE = 30000;
    /** R3: 선점은 5분간 유효하다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration VALIDITY = Duration.ofMinutes(5);
    /** UUID v4 문자열(36자, 소문자 16진수와 하이픈, 결정 0571의 2번). */
    private static final String UUID_V4 = "[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}";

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

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password");
        bob = testUsers.create("bob", "bob-password");
        venue = performances.createVenue("결제홀");
        performance = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT, PRICE, "/posters/payment-test.svg");
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
    }

    @Test
    @DisplayName("결제 준비는 201 { orderId(UUID v4), orderName('{작품 제목} {좌석 수}석'), amount(가격 × 좌석 수), gateway(FAKE), clientKey(null) }이고 "
            + "결제 행 READY를 주문 번호·금액과 함께 남긴다. 토스는 부르지 않고 선점·좌석은 그대로다")
    void preparesOrder() throws Exception {
        long hold = createHold(alice, a1, a2);
        clock.advance(Duration.ofMinutes(1));

        MvcResult result = mockMvc.perform(prepare(alice, hold))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.*", hasSize(5)))
                .andExpect(jsonPath("$.orderId").value(matchesPattern(UUID_V4)))
                .andExpect(jsonPath("$.orderName").value("작은 방의 햄릿 2석"))
                .andExpect(jsonPath("$.amount").value(PRICE * 2))
                .andExpect(jsonPath("$.gateway").value("FAKE"))
                .andExpect(jsonPath("$.clientKey").value(nullValue()))
                .andReturn();
        assertThat(result.getResponse().getContentAsString()).as("clientKey는 null이어도 항목이 있다").contains("\"clientKey\":null");

        Order order = PaymentRequests.order(alice, result);
        Map<String, Object> row = payments.paymentOfOrder(order.orderId());
        assertThat(row).containsEntry("user_id", alice)
                .containsEntry("hold_id", hold)
                .containsEntry("amount", (long) PRICE * 2)
                .containsEntry("status", "READY")
                .containsEntry("reservation_id", null)
                .containsEntry("payment_key", null)
                .containsEntry("response_status", null);
        assertThat(payments.countPayments()).isEqualTo(1);
        assertThat(toss.confirms().callCount() + toss.cancels().callCount() + toss.lookups().callCount()).isZero();
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
        assertThat(holds.seatHoldId(a1)).isEqualTo(hold);
        assertThat(payments.countReservations()).isZero();
    }

    @Test
    @DisplayName("한 선점에 여러 번 준비할 수 있고 부를 때마다 새 주문(다른 주문 번호)이다")
    void eachPrepareIsANewOrder() throws Exception {
        long hold = createHold(alice, a1);

        Order first = prepareOrder(alice, hold);
        Order second = prepareOrder(alice, hold);

        assertThat(first.orderId()).isNotEqualTo(second.orderId());
        assertThat(payments.paymentStatusesOf(hold)).containsExactly("READY", "READY");
        assertThat(first.amount()).isEqualTo(second.amount()).isEqualTo(PRICE);
    }

    @Test
    @DisplayName("주문 이름이 100자를 넘으면 제목을 잘라 '{제목} {좌석 수}석'을 100자에 맞춘다")
    void longOrderNameIsCut() throws Exception {
        String title = "가".repeat(120);
        long longPerformance = performances.createPerformance(title, venue, STARTS_AT.plusSeconds(1), PRICE);
        long seat = performances.addSeat(longPerformance, "A", 1, 1, 1);
        long hold = holdId(mockMvc.perform(hold(alice, longPerformance, seat)).andExpect(status().isCreated()).andReturn());

        mockMvc.perform(prepare(alice, hold))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderName").value("가".repeat(97) + " 1석"));
    }

    @Test
    @DisplayName("R2: 결제 준비 뒤 결제창에 있는 동안에도 그 선점은 보유 좌석 수에 든다(같은 사용자가 같은 공연에 새로 선점해 4석을 넘으면 409 HOLD_LIMIT_EXCEEDED)")
    void preparedHoldStillCountsTowardsLimit() throws Exception {
        long a4 = performances.addSeat(performance, "A", 4, 1, 4);
        long a5 = performances.addSeat(performance, "A", 5, 1, 5);
        long hold = createHold(alice, a1, a2, a3);
        prepareOrder(alice, hold);

        expectProblem(mockMvc.perform(hold(alice, performance, a4, a5)), 409, "HOLD_LIMIT_EXCEEDED");
        mockMvc.perform(hold(alice, performance, a4)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("R3: 결제 준비는 선점의 만료 시각을 늘리지 않고, 결제창에 있는 동안 만료 시각이 지나면 다른 사용자가 그 좌석을 선점할 수 있다")
    void prepareDoesNotExtendHold() throws Exception {
        long hold = createHold(alice, a1);
        Timestamp expiresAt = payments.holdExpiresAt(hold);
        clock.advance(Duration.ofMinutes(4));

        prepareOrder(alice, hold);

        assertThat(payments.holdExpiresAt(hold)).isEqualTo(expiresAt);
        clock.setInstant(expiresAt.toInstant().minusSeconds(1));
        expectProblem(mockMvc.perform(hold(bob, performance, a1)), 409, "SEAT_ALREADY_HELD");
        clock.setInstant(expiresAt.toInstant());
        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("R4: 만료 시각 1초 전에는 준비되고, 만료 시각과 같은 순간에는 409 HOLD_EXPIRED이며 결제 행을 만들지 않는다")
    void expiryBoundary() throws Exception {
        long hold = createHold(alice, a1);
        Instant expiresAt = clock.instant().plus(VALIDITY);

        clock.setInstant(expiresAt.minusSeconds(1));
        mockMvc.perform(prepare(alice, hold)).andExpect(status().isCreated());
        clock.setInstant(expiresAt);
        expectProblem(mockMvc.perform(prepare(alice, hold)), 409, "HOLD_EXPIRED");

        assertThat(payments.countPayments()).isEqualTo(1);
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("R7: 공연 시작 시각과 같은 순간의 준비는 409 PERFORMANCE_STARTED이고(선점이 만료됐어도 이것이 먼저) 결제 행을 만들지 않는다")
    void startedPerformanceComesFirst() throws Exception {
        long late = performances.createPerformance("곧 시작 공연", venue, clock.instant().plus(Duration.ofMinutes(2)), PRICE);
        long seat = performances.addSeat(late, "A", 1, 1, 1);
        long hold = holdId(mockMvc.perform(hold(alice, late, seat)).andExpect(status().isCreated()).andReturn());

        clock.advance(Duration.ofMinutes(2).minusSeconds(1));
        mockMvc.perform(prepare(alice, hold)).andExpect(status().isCreated());
        clock.advance(Duration.ofSeconds(1));
        expectProblem(mockMvc.perform(prepare(alice, hold)), 409, "PERFORMANCE_STARTED");
        // 선점 만료(5분)가 지나도 시작이 먼저다.
        clock.advance(VALIDITY);
        expectProblem(mockMvc.perform(prepare(alice, hold)), 409, "PERFORMANCE_STARTED");

        assertThat(payments.countPayments()).isEqualTo(1);
    }

    @Test
    @DisplayName("다른 사용자의 선점, 해제된 선점, 결제된 선점, 없는 선점은 404 NOT_FOUND이고 결제 행을 만들지 않는다")
    void notFoundHolds() throws Exception {
        long bobsHold = createHold(bob, a1);
        long released = createHold(alice, a2);
        mockMvc.perform(HoldRequests.release(alice, released)).andExpect(status().isNoContent());
        long paid = createHold(alice, a3);
        prepareAndConfirm(alice, paid).andExpect(status().isCreated());
        long missing = Math.max(bobsHold, paid) + 1000;
        int before = payments.countPayments();

        expectProblem(mockMvc.perform(prepare(alice, bobsHold)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(prepare(alice, released)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(prepare(alice, paid)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(prepare(alice, missing)), 404, "NOT_FOUND")
                .andExpect(jsonPath("$.detail").value("선점을 찾을 수 없습니다."));

        assertThat(payments.countPayments()).isEqualTo(before);
        // 주인은 준비할 수 있다(404가 선점이 없어서가 아니라 다른 사용자의 선점이라서다).
        mockMvc.perform(prepare(bob, bobsHold)).andExpect(status().isCreated());
    }

    static Stream<Arguments> invalidBodies() {
        // {h}는 내 유효한 선점의 id로 바꾼다. 400이 아니면 그대로 준비될 값이다.
        return Stream.of(
                Arguments.of("빈 객체", "{}"),
                Arguments.of("holdId가 null", "{\"holdId\":null}"),
                Arguments.of("holdId가 0", "{\"holdId\":0}"),
                Arguments.of("holdId가 음수", "{\"holdId\":-1}"),
                Arguments.of("holdId가 소수(잘라 받지 않는다)", "{\"holdId\":{h}.5}"),
                Arguments.of("holdId에 소수점이 있는 수", "{\"holdId\":{h}.0}"),
                Arguments.of("holdId가 지수 표기", "{\"holdId\":{h}e0}"),
                Arguments.of("holdId가 문자열", "{\"holdId\":\"{h}\"}"),
                Arguments.of("holdId가 배열", "{\"holdId\":[{h}]}"),
                Arguments.of("holdId가 long 범위 밖", "{\"holdId\":99999999999999999999}"),
                Arguments.of("JSON이 아님", "{\"holdId\":{h}"),
                Arguments.of("본문 없음", ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    @DisplayName("holdId가 없거나, 양수가 아니거나, JSON 정수가 아니면(소수·지수 표기·문자열, 결정 0072) 400 INVALID_INPUT이고 결제 행을 만들지 않는다")
    void invalidBodyIsInvalidInput(String description, String template) throws Exception {
        long hold = createHold(alice, a1);

        expectProblem(mockMvc.perform(prepareWithBody(alice, template.replace("{h}", String.valueOf(hold)))), 400, "INVALID_INPUT");

        assertThat(payments.countPayments()).isZero();
    }

    @Test
    @DisplayName("요청 헤더 Idempotency-Key는 받지 않는다: 잘못된 값이나 여러 개가 와도 쓰지 않고 준비한다(결정 0570)")
    void idempotencyKeyHeaderIsIgnored() throws Exception {
        long hold = createHold(alice, a1);

        mockMvc.perform(prepare(alice, hold).header("Idempotency-Key", " ")).andExpect(status().isCreated());
        mockMvc.perform(prepare(alice, hold).header("Idempotency-Key", "k".repeat(101), "other")).andExpect(status().isCreated());

        assertThat(payments.paymentStatusesOf(hold)).containsExactly("READY", "READY");
    }

    @Test
    @DisplayName("결제 준비 오류는 6.7 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 404 → 409 PERFORMANCE_STARTED → 409 HOLD_EXPIRED)")
    void errorsFollowTheTableOrder() throws Exception {
        long bobsHold = createHold(bob, a1);
        long alicesHold = createHold(alice, a2);
        clock.advance(VALIDITY);

        // 401이 400보다 먼저: 토큰 없이 잘못된 본문
        expectProblem(mockMvc.perform(post("/api/payments").contentType(MediaType.APPLICATION_JSON).content("{}")), 401, "AUTH_REQUIRED");
        // 400이 404보다 먼저: 양수가 아닌 holdId(없는 선점이기도 하다)
        expectProblem(mockMvc.perform(prepareWithBody(alice, "{\"holdId\":0}")), 400, "INVALID_INPUT");
        // 404가 409보다 먼저: 다른 사용자의 만료된 선점
        expectProblem(mockMvc.perform(prepare(alice, bobsHold)), 404, "NOT_FOUND");
        // 내 만료된 선점은 409 HOLD_EXPIRED
        expectProblem(mockMvc.perform(prepare(alice, alicesHold)), 409, "HOLD_EXPIRED");

        assertThat(payments.countPayments()).isZero();
    }

    @Test
    @DisplayName("R6: 토큰이 없거나 잘못되면 401 AUTH_REQUIRED이고 결제 행을 만들지 않는다")
    void requiresToken() throws Exception {
        long hold = createHold(alice, a1);

        expectProblem(mockMvc.perform(post("/api/payments").contentType(MediaType.APPLICATION_JSON).content(PaymentRequests.prepareBody(hold))),
                401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(post("/api/payments").header("Authorization", "Bearer not-a-token")
                .contentType(MediaType.APPLICATION_JSON).content(PaymentRequests.prepareBody(hold))), 401, "AUTH_REQUIRED");

        assertThat(payments.countPayments()).isZero();
    }

    @Test
    @DisplayName("결제 준비의 만든 시각은 요청 시각이다(주문 정리가 선점 만료 시각으로 찾으므로 판정에는 쓰지 않는다)")
    void createdAtIsRequestTime() throws Exception {
        long hold = createHold(alice, a1);
        clock.advance(Duration.ofSeconds(90));

        Order order = prepareOrder(alice, hold);

        assertThat(payments.paymentOfOrder(order.orderId()).get("approved_at")).isNull();
        Timestamp createdAt = jdbcCreatedAt(order.orderId());
        assertThat(createdAt.toInstant()).isEqualTo(clock.instant());
    }

    private Timestamp jdbcCreatedAt(String orderId) {
        return payments.paymentCreatedAt(orderId);
    }

    private long createHold(long userId, long... seatIds) throws Exception {
        return holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }
}
