package com.curtaincall.payment.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.confirm;
import static com.curtaincall.support.PaymentRequests.confirmWithBody;
import static com.curtaincall.support.PaymentRequests.paymentId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.payment.domain.TossPayments.ConfirmRequest;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestTokens;

/**
 * 결제 승인 API({@code POST /api/payments/confirm}, spec 6.7)와 R4·R6·R7. 같은 주문 번호로 다시 보낸 요청(저장한 응답)은 {@code PaymentConfirmIdempotencyApiTest}가,
 * 동시에 오는 요청은 {@code PaymentConcurrencyTest}가 다룬다.
 *
 * <p>선점은 API로 만들고 결제 준비로 주문을 만든 뒤, 토스 결제창에서 돌아온 값(주문 번호, 결제 키, 금액)으로 승인을 요청한다. 응답과 함께 DB 최종 상태(결제 행, 선점,
 * 좌석, 예매)와 가짜 토스가 받은 승인 요청을 본다. 토스 승인을 부르지 않은 요청은 "결제가 READY 그대로이고 선점과 좌석이 그대로"인지 확인한다.
 */
class PaymentConfirmApiTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final int PRICE = 30000;
    /** R3: 선점은 5분간 유효하다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration VALIDITY = Duration.ofMinutes(5);

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private JwtEncoder jwtEncoder;

    private long alice;
    private long bob;
    private long venue;
    private long performance;
    private long a1;
    private long a2;
    private long a3;
    private long a4;

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password");
        bob = testUsers.create("bob", "bob-password");
        venue = performances.createVenue("결제홀");
        performance = performances.createPerformance("결제 공연", venue, STARTS_AT, PRICE, "/posters/payment-test.svg");
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
        a4 = performances.addSeat(performance, "A", 4, 1, 4);
    }

    @Test
    @DisplayName("승인되면 201 { paymentId, amount, reservation }이고 토스 승인을 주문 번호·결제 키·준비한 금액·토스 멱등 키 confirm-{주문 번호}로 한 번 부르며, "
            + "결제는 SUCCEEDED(결제 키, 승인 시각, 예매), 선점은 PAID, 좌석은 SOLD(holdId 없음)가 되고 예매가 생긴다")
    void approvedPaymentCreatesReservation() throws Exception {
        // 요청 순서, id 순서와 다른 표시 순서(A2, A10, B1)를 만든다. 예매의 좌석은 row·number 오름차순이다.
        long b1 = performances.addSeat(performance, "B", 1, 2, 1);
        long a10 = performances.addSeat(performance, "A", 10, 1, 10);
        long hold = createHold(alice, b1, a10, a2);
        Order order = prepareOrder(alice, hold);
        clock.setInstant(Instant.parse("2026-12-01T10:03:00Z"));

        MvcResult result = mockMvc.perform(confirm(alice, order.orderId(), "tgen_20261202140312abcde", order.amount()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.*", hasSize(3)))
                .andExpect(jsonPath("$.paymentId").isNumber())
                .andExpect(jsonPath("$.amount").value(PRICE * 3))
                .andExpect(jsonPath("$.reservation.*", hasSize(5)))
                .andExpect(jsonPath("$.reservation.id").isNumber())
                .andExpect(jsonPath("$.reservation.performance.*", hasSize(6)))
                .andExpect(jsonPath("$.reservation.performance.id").value(performance))
                .andExpect(jsonPath("$.reservation.performance.title").value("결제 공연"))
                .andExpect(jsonPath("$.reservation.performance.venue").value("결제홀"))
                .andExpect(jsonPath("$.reservation.performance.startsAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$.reservation.performance.price").value(PRICE))
                .andExpect(jsonPath("$.reservation.performance.posterUrl").value("/posters/payment-test.svg"))
                .andExpect(jsonPath("$.reservation.seats[*].id", contains(asInt(a2), asInt(a10), asInt(b1))))
                .andExpect(jsonPath("$.reservation.seats[*].row", contains("A", "A", "B")))
                .andExpect(jsonPath("$.reservation.seats[*].number", contains(2, 10, 1)))
                .andExpect(jsonPath("$.reservation.seats[0].*", hasSize(3)))
                .andExpect(jsonPath("$.reservation.amount").value(PRICE * 3))
                .andExpect(jsonPath("$.reservation.reservedAt").value("2026-12-01T10:03:00Z"))
                .andReturn();

        assertThat(toss.confirms().requests()).containsExactly(
                new ConfirmRequest(order.orderId(), "tgen_20261202140312abcde", PRICE * 3L, "confirm-" + order.orderId()));
        long reservation = reservationId(result);
        long payment = paymentId(result);
        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
        for (long seat : new long[] {a2, a10, b1}) {
            assertThat(holds.seatStatus(seat)).as("좌석 " + seat).isEqualTo("SOLD");
            assertThat(holds.seatHoldId(seat)).as("좌석 " + seat).isNull();
        }
        assertThat(payments.reservationSeatIds(reservation)).containsExactlyInAnyOrder(a2, a10, b1);
        assertThat(payments.reservation(reservation)).containsEntry("user_id", alice)
                .containsEntry("performance_id", performance)
                .containsEntry("hold_id", hold)
                .containsEntry("amount", (long) PRICE * 3);
        assertThat(payments.payment(payment)).containsEntry("user_id", alice)
                .containsEntry("hold_id", hold)
                .containsEntry("order_id", order.orderId())
                .containsEntry("amount", (long) PRICE * 3)
                .containsEntry("status", "SUCCEEDED")
                .containsEntry("reservation_id", reservation)
                .containsEntry("payment_key", "tgen_20261202140312abcde")
                .containsEntry("approved_at", Timestamp.from(Instant.parse("2026-12-01T10:03:00Z")))
                .containsEntry("response_status", 201);
        assertThat(payments.countPayments()).as("결제 준비가 만든 행 하나가 승인된다").isEqualTo(1);
        // 다른 좌석은 그대로다.
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("승인되면 공연 상세에서 그 좌석은 SOLD다")
    void soldSeatsAppearSoldInPerformanceDetail() throws Exception {
        long hold = createHold(alice, a1, a2);

        prepareAndConfirm(alice, hold).andExpect(status().isCreated());

        mockMvc.perform(get("/api/performances/{performanceId}", performance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats[*].status", contains("SOLD", "SOLD", "AVAILABLE", "AVAILABLE")));
        clock.advance(VALIDITY.plusHours(1));
        mockMvc.perform(get("/api/performances/{performanceId}", performance))
                .andExpect(jsonPath("$.seats[*].status", contains("SOLD", "SOLD", "AVAILABLE", "AVAILABLE")));
    }

    @Test
    @DisplayName("R4: 결제창에서 돌아온 승인이 선점 만료 시각 1초 전이면 201이다")
    void confirmOneSecondBeforeExpiryIsApproved() throws Exception {
        long hold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, hold);
        clock.setInstant(clock.instant().plus(VALIDITY).minusSeconds(1));

        MvcResult result = mockMvc.perform(confirm(order)).andExpect(status().isCreated()).andReturn();

        assertThat(payments.reservationSeatIds(reservationId(result))).containsExactly(a1, a2);
        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
        assertThat(toss.confirms().callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("R4: 결제창에서 돌아온 승인이 선점 만료 시각과 같은 순간이면 409 HOLD_EXPIRED이고 토스 승인(가짜 토스)을 부르지 않으며, 결제는 READY에 응답만 저장한다")
    void confirmAtExpiryIsRejectedWithoutCallingToss() throws Exception {
        long hold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, hold);
        clock.setInstant(clock.instant().plus(VALIDITY));

        expectProblem(mockMvc.perform(confirm(order)), 409, "HOLD_EXPIRED");

        assertThat(toss.confirms().callCount()).isZero();
        assertNotCharged(hold);
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", 409);
    }

    @Test
    @DisplayName("R4: 만료 뒤 다른 사용자가 좌석을 선점했으면 원래 사용자의 승인은 409 HOLD_EXPIRED이고 토스를 부르지 않으며 다른 사용자의 선점은 그대로다")
    void confirmAfterSeatWasTakenOverIsRejected() throws Exception {
        long alicesHold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, alicesHold);
        clock.advance(VALIDITY);
        long bobsHold = createHold(bob, a1);

        expectProblem(mockMvc.perform(confirm(order)), 409, "HOLD_EXPIRED");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.countReservations()).isZero();
        assertThat(holds.holdStatus(bobsHold)).isEqualTo("ACTIVE");
        assertThat(holds.seatHoldId(a1)).isEqualTo(bobsHold);
        assertThat(holds.holdStatus(alicesHold)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("토스가 승인을 거절하면 402 PAYMENT_FAILED이고 결제는 FAILED, 예매는 없으며 선점·좌석·만료 시각은 그대로다(다시 결제할 수 있다)")
    void declinedConfirmKeepsHold() throws Exception {
        long hold = createHold(alice, a1, a2);
        Timestamp expiresAt = payments.holdExpiresAt(hold);
        Order order = prepareOrder(alice, hold);
        clock.advance(Duration.ofMinutes(2));
        toss.confirms().declineNext();

        mockMvc.perform(confirm(order))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.status").value(402))
                .andExpect(jsonPath("$.code").value("PAYMENT_FAILED"))
                .andExpect(jsonPath("$.detail").value("결제가 승인되지 않았습니다."));

        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "FAILED")
                .containsEntry("payment_key", null)
                .containsEntry("reservation_id", null)
                .containsEntry("response_status", 402);
        assertThat(payments.holdExpiresAt(hold)).isEqualTo(expiresAt);
        assertNotCharged(hold);
        mockMvc.perform(HoldRequests.getHold(alice, hold)).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ACTIVE"));
        // 결제 준비부터 다시 하면(새 주문) 승인된다.
        prepareAndConfirm(alice, hold).andExpect(status().isCreated());
        assertThat(payments.paymentStatusesOf(hold)).containsExactly("FAILED", "SUCCEEDED");
    }

    @Test
    @DisplayName("다른 주문으로 이미 결제된 선점, 해제된 선점의 주문은 404 NOT_FOUND이고 토스를 부르지 않으며 그 주문에 응답을 저장한다")
    void ordersOfPaidOrReleasedHoldsAreNotFound() throws Exception {
        long paid = createHold(alice, a1);
        Order stale = prepareOrder(alice, paid);
        prepareAndConfirm(alice, paid).andExpect(status().isCreated());
        long released = createHold(alice, a2);
        Order releasedOrder = prepareOrder(alice, released);
        mockMvc.perform(HoldRequests.release(alice, released)).andExpect(status().isNoContent());
        toss.reset();

        expectProblem(mockMvc.perform(confirm(stale)), 404, "NOT_FOUND").andExpect(jsonPath("$.detail").value("선점을 찾을 수 없습니다."));
        expectProblem(mockMvc.perform(confirm(releasedOrder)), 404, "NOT_FOUND");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.paymentOfOrder(stale.orderId())).containsEntry("status", "READY").containsEntry("response_status", 404);
        assertThat(payments.paymentOfOrder(releasedOrder.orderId())).containsEntry("status", "READY").containsEntry("response_status", 404);
        assertThat(payments.countReservationsOf(paid)).isEqualTo(1);
    }

    @Test
    @DisplayName("R6: 다른 사용자의 주문 번호, 없는 주문 번호로 승인을 요청하면 404 NOT_FOUND이고 토스 승인을 부르지 않으며 그 주문에 아무것도 저장하지 않는다")
    void othersOrMissingOrderIsNotFound() throws Exception {
        long bobsHold = createHold(bob, a1);
        Order bobsOrder = prepareOrder(bob, bobsHold);

        expectProblem(mockMvc.perform(confirm(alice, bobsOrder.orderId(), "tgen_key", bobsOrder.amount())), 404, "NOT_FOUND")
                .andExpect(jsonPath("$.detail").value("주문을 찾을 수 없습니다."));
        expectProblem(mockMvc.perform(confirm(alice, "c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f", "tgen_key", PRICE)), 404, "NOT_FOUND");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.paymentOfOrder(bobsOrder.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
        // 주인은 같은 주문을 승인할 수 있다(저장한 응답이 없어 처음 온 요청처럼 처리한다).
        mockMvc.perform(confirm(bobsOrder)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("요청 금액이 준비한 금액과 다르면 400 INVALID_INPUT이고 토스 승인을 부르지 않으며 저장하지 않는다(같은 주문을 맞는 금액으로 다시 보내면 201)")
    void amountMismatchIsInvalidInput() throws Exception {
        long hold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, hold);
        String key = PaymentRequests.paymentKey(order.orderId());

        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), key, order.amount() - 1)), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), key, order.amount() + 1)), 400, "INVALID_INPUT");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
        assertNotCharged(hold);
        mockMvc.perform(confirm(order)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("토스 승인의 결과를 모르면(토스 5xx·시간 초과) 502 PAYMENT_GATEWAY_ERROR이고 아무것도 저장하지 않아 결제는 READY, 선점·좌석은 그대로다")
    void unknownResultIsBadGateway() throws Exception {
        long hold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, hold);
        toss.confirms().unknownNext(false);

        expectProblem(mockMvc.perform(confirm(order)), 502, "PAYMENT_GATEWAY_ERROR")
                .andExpect(jsonPath("$.detail").value("결제 서비스에서 응답을 받지 못했습니다."));

        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
        assertNotCharged(hold);
    }

    @Test
    @DisplayName("승인 뒤 우리 쪽 예상하지 못한 오류는 500 INTERNAL_ERROR이고 되돌려져 결제는 READY, 선점·좌석은 그대로이며 예매가 없다")
    void unexpectedErrorRollsBack() throws Exception {
        long hold = createHold(alice, a1, a2);
        Order order = prepareOrder(alice, hold);
        toss.confirms().failNext();

        expectProblem(mockMvc.perform(confirm(order)), 500, "INTERNAL_ERROR");

        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
        assertNotCharged(hold);
    }

    @Test
    @DisplayName("주문 정리가 닫은 주문(CLOSED)은 선점이 유효해 보여도 토스 승인을 부르지 않고 500이다(정리는 선점 만료 뒤에만 닫으므로 정상 흐름에는 없다)")
    void closedOrderIsNeverConfirmed() throws Exception {
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);
        payments.updatePaymentStatus(order.orderId(), "CLOSED");

        expectProblem(mockMvc.perform(confirm(order)), 500, "INTERNAL_ERROR");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("CLOSED");
        assertNotCharged(hold);
    }

    static Stream<Arguments> invalidBodies() {
        // {o}는 내 주문 번호, {a}는 그 금액으로 바꾼다. 400이 아니면 그대로 승인될 값이다.
        return Stream.of(
                Arguments.of("빈 객체", "{}"),
                Arguments.of("orderId 없음", "{\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("paymentKey 없음", "{\"orderId\":\"{o}\",\"amount\":{a}}"),
                Arguments.of("amount 없음", "{\"orderId\":\"{o}\",\"paymentKey\":\"k\"}"),
                Arguments.of("orderId가 null", "{\"orderId\":null,\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("orderId 5자", "{\"orderId\":\"abcde\",\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("orderId 65자", "{\"orderId\":\"" + "a".repeat(65) + "\",\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("orderId에 허용 밖 문자(.)", "{\"orderId\":\"{o}.\",\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("orderId에 공백", "{\"orderId\":\" {o}\",\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("orderId에 한글", "{\"orderId\":\"주문{o}\",\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("orderId가 숫자(문자열로 바꿔 받지 않는다)", "{\"orderId\":12345678,\"paymentKey\":\"k\",\"amount\":{a}}"),
                Arguments.of("paymentKey가 빈 문자열", "{\"orderId\":\"{o}\",\"paymentKey\":\"\",\"amount\":{a}}"),
                Arguments.of("paymentKey 201자", "{\"orderId\":\"{o}\",\"paymentKey\":\"" + "k".repeat(201) + "\",\"amount\":{a}}"),
                Arguments.of("paymentKey에 공백", "{\"orderId\":\"{o}\",\"paymentKey\":\"k k\",\"amount\":{a}}"),
                Arguments.of("paymentKey에 한글", "{\"orderId\":\"{o}\",\"paymentKey\":\"키\",\"amount\":{a}}"),
                Arguments.of("paymentKey에 제어 문자", "{\"orderId\":\"{o}\",\"paymentKey\":\"k\\u007f\",\"amount\":{a}}"),
                Arguments.of("paymentKey가 불리언", "{\"orderId\":\"{o}\",\"paymentKey\":true,\"amount\":{a}}"),
                Arguments.of("amount가 0", "{\"orderId\":\"{o}\",\"paymentKey\":\"k\",\"amount\":0}"),
                Arguments.of("amount가 음수", "{\"orderId\":\"{o}\",\"paymentKey\":\"k\",\"amount\":-{a}}"),
                Arguments.of("amount가 소수", "{\"orderId\":\"{o}\",\"paymentKey\":\"k\",\"amount\":{a}.5}"),
                Arguments.of("amount가 문자열", "{\"orderId\":\"{o}\",\"paymentKey\":\"k\",\"amount\":\"{a}\"}"),
                Arguments.of("JSON이 아님", "{\"orderId\":\"{o}\""),
                Arguments.of("본문 없음", ""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidBodies")
    @DisplayName("orderId가 토스 형식(영문·숫자·-_=, 6~64자)이 아니거나, paymentKey가 ASCII 출력 문자 1~200자가 아니거나, amount가 양의 정수가 아니면 "
            + "400 INVALID_INPUT이고 토스를 부르지 않으며 저장하지 않는다")
    void invalidBodyIsInvalidInput(String description, String template) throws Exception {
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);

        expectProblem(mockMvc.perform(confirmWithBody(alice,
                template.replace("{o}", order.orderId()).replace("{a}", String.valueOf(order.amount())))), 400, "INVALID_INPUT");

        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
    }

    @Test
    @DisplayName("형식 경계: orderId 6자·64자(허용 문자 -_= 포함)와 paymentKey 200자(ASCII 출력 문자 전부)는 받는다(없는 주문이라 404)")
    void formatBoundariesAreAccepted() throws Exception {
        StringBuilder visible = new StringBuilder();
        for (int c = 0x21; c <= 0x7E; c++) {
            if (c != '"' && c != '\\') {
                visible.append((char) c);
            }
        }
        String key200 = (visible.toString() + "k".repeat(200)).substring(0, 200);

        expectProblem(mockMvc.perform(confirm(alice, "abc-_=", "k", 1)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(confirm(alice, "Az09-_=".repeat(9) + "x", "!", 1)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(confirm(alice, "o".repeat(64), key200, 1)), 404, "NOT_FOUND");

        assertThat(toss.confirms().callCount()).isZero();
    }

    @Test
    @DisplayName("요청 헤더 Idempotency-Key는 받지 않는다: 잘못된 값이 와도 쓰지 않고 승인한다(결정 0570)")
    void idempotencyKeyHeaderIsIgnored() throws Exception {
        long hold = createHold(alice, a1);
        Order order = prepareOrder(alice, hold);

        mockMvc.perform(confirm(order).header("Idempotency-Key", "  ", "two")).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("결제 승인 오류는 6.7 표의 순서로 처음 걸린 하나만 돌려준다(401 → 400 → 404 → 409 → 400 금액 → 402 → 502)")
    void errorsFollowTheTableOrder() throws Exception {
        long bobsHold = createHold(bob, a1);
        Order bobsOrder = prepareOrder(bob, bobsHold);
        long alicesExpiring = createHold(alice, a2);
        Order expiring = prepareOrder(alice, alicesExpiring);
        clock.advance(VALIDITY);
        long alicesValid = createHold(alice, a3, a4);
        Order valid = prepareOrder(alice, alicesValid);
        String key = PaymentRequests.paymentKey(valid.orderId());

        // 401이 400보다 먼저: 토큰 없이 잘못된 본문
        expectProblem(mockMvc.perform(post("/api/payments/confirm").contentType(MediaType.APPLICATION_JSON).content("{}")),
                401, "AUTH_REQUIRED");
        // 400이 404보다 먼저: 다른 사용자의 주문 번호에 잘못된 금액
        expectProblem(mockMvc.perform(confirm(alice, bobsOrder.orderId(), key, 0)), 400, "INVALID_INPUT");
        // 404가 409보다 먼저: 다른 사용자의 만료된 선점의 주문
        expectProblem(mockMvc.perform(confirm(alice, bobsOrder.orderId(), key, bobsOrder.amount())), 404, "NOT_FOUND");
        // 409가 금액 불일치(400)보다 먼저: 내 만료된 선점의 주문을 틀린 금액으로
        toss.confirms().declineNext();
        expectProblem(mockMvc.perform(confirm(alice, expiring.orderId(), key, expiring.amount() + 1)), 409, "HOLD_EXPIRED");
        // 금액 불일치(400)가 토스 거절(402)보다 먼저: 거절 지정이 남아 있어도 토스를 부르지 않는다.
        expectProblem(mockMvc.perform(confirm(alice, valid.orderId(), key, valid.amount() + 1)), 400, "INVALID_INPUT");
        assertThat(toss.confirms().callCount()).isZero();
        // 거절 지정이 남아 있어 맞는 금액이면 402다.
        expectProblem(mockMvc.perform(confirm(valid)), 402, "PAYMENT_FAILED");
        // 결과 모름(502)은 토스를 부른 뒤다.
        Order another = prepareOrder(alice, alicesValid);
        toss.confirms().unknownNext(false);
        expectProblem(mockMvc.perform(confirm(another)), 502, "PAYMENT_GATEWAY_ERROR");

        assertThat(toss.confirms().callCount()).isEqualTo(2);
        assertThat(payments.countReservations()).isZero();
    }

    @Test
    @DisplayName("R6: 결제 준비·승인 모두 토큰이 없으면 401 AUTH_REQUIRED이고, 유효한 토큰이면 결제하고 내 예매에 나온다")
    void validTokenCanPrepareConfirmAndListReservations() throws Exception {
        long hold = createHold(alice, a1, a2);
        String token = TestTokens.sign(jwtEncoder, alice, clock.instant(), clock.instant().plus(Duration.ofHours(1)));
        Order order = prepareOrder(alice, hold);

        expectProblem(mockMvc.perform(post("/api/payments/confirm").contentType(MediaType.APPLICATION_JSON)
                .content(PaymentRequests.confirmBody(order.orderId(), "k", order.amount()))), 401, "AUTH_REQUIRED");
        assertThat(toss.confirms().callCount()).isZero();

        MvcResult prepared = mockMvc.perform(post("/api/payments")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PaymentRequests.prepareBody(hold)))
                .andExpect(status().isCreated())
                .andReturn();
        Order tokenOrder = PaymentRequests.order(alice, prepared);
        MvcResult paid = mockMvc.perform(post("/api/payments/confirm")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(PaymentRequests.confirmBody(tokenOrder.orderId(), "tgen_key", tokenOrder.amount())))
                .andExpect(status().isCreated())
                .andReturn();
        mockMvc.perform(get("/api/reservations").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(reservationId(paid)));
    }

    @Test
    @DisplayName("토큰의 사용자가 DB에 없으면 그 사용자의 주문이 없으므로 승인은 404 NOT_FOUND이고 토스를 부르지 않는다")
    void missingTokenUserIsNotHandled() throws Exception {
        long ghost = Math.max(alice, bob) + 1000;

        expectProblem(mockMvc.perform(confirm(ghost, "c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f", "k", 1)), 404, "NOT_FOUND");

        assertThat(toss.confirms().callCount()).isZero();
    }

    private long createHold(long userId, long... seatIds) throws Exception {
        return holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
    }

    /** 결제되지 않았다: 예매가 없고 선점과 좌석이 그대로다. */
    private void assertNotCharged(long hold) {
        assertThat(payments.countReservations()).isZero();
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");
        for (long seat : holds.seatIdsOf(hold)) {
            assertThat(holds.seatStatus(seat)).isEqualTo("HELD");
            assertThat(holds.seatHoldId(seat)).isEqualTo(hold);
        }
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    /** JsonPath는 작은 정수를 Integer로 읽는다. 테스트 데이터의 id는 작으므로 int로 바꿔 비교한다. */
    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
