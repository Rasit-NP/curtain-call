package com.curtaincall.payment.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.confirm;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.payment.domain.TossPayments.ConfirmRequest;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.ReservationRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * R5: 주문 번호가 결제 승인의 멱등 키다(spec 6.7.1, 결정 0570·0572). 처리한 승인(201, 402, 404, 409)은 그 주문의 결제 행에 요청(결제 키, 금액)과 응답을 저장하고,
 * 같은 사용자가 같은 주문 번호·같은 결제 키·같은 금액으로 다시 보내면 토스를 부르지 않고 저장한 응답을 그대로 준다. 400·500·502는 저장하지 않는다.
 *
 * <p>테스트마다 처음 요청을 보낸 뒤, 다시 처리하면 결과가 달라지는 상황(선점이 결제됨·해제됨·만료됨, 거절 지정이 없음)을 만들고 같은 주문으로 보낸다.
 * 응답(상태, Content-Type, 본문 문자열)이 처음과 같은지와 함께 가짜 토스의 호출 횟수, 결제·예매 행을 본다.
 */
class PaymentConfirmIdempotencyApiTest extends IntegrationTest {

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

    private long alice;
    private long performance;
    private long a1;
    private long a2;
    private long a3;

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password");
        long venue = performances.createVenue("멱등홀");
        performance = performances.createPerformance("멱등 공연", venue, STARTS_AT, PRICE);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
    }

    @Test
    @DisplayName("R5: 같은 주문 번호로 승인을 두 번 요청하면 두 번 다 같은 201이고 예매는 하나이며, 토스 승인(가짜 토스)은 한 번만 부른다")
    void sameOrderTwiceReturnsTheSameApproval() throws Exception {
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        MvcResult first = mockMvc.perform(confirm(order)).andExpect(status().isCreated()).andReturn();

        MvcResult again = mockMvc.perform(confirm(order)).andReturn();

        assertSameResponse(again, first);
        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(payments.countReservationsOf(hold)).isEqualTo(1);
        assertThat(payments.paymentStatusesOf(hold)).containsExactly("SUCCEEDED");
    }

    @Test
    @DisplayName("R5: 402로 거절된 주문을 같은 주문 번호로 다시 보내면 토스를 다시 부르지 않고 같은 402이며, 선점이 해제·만료돼도 같다")
    void declinedOrderIsNotRetried() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);
        toss.confirms().declineNext();
        MvcResult first = mockMvc.perform(confirm(order)).andExpect(status().isPaymentRequired()).andReturn();

        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);
        clock.advance(VALIDITY);
        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);
        mockMvc.perform(HoldRequests.release(alice, hold)).andExpect(status().isNoContent());
        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);

        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("FAILED");
    }

    @Test
    @DisplayName("R5: 404·409로 끝난 주문도 저장해, 같은 주문 번호로 다시 보내면 토스를 부르지 않고 같은 응답이다(그 사이 상황이 바뀌어도)")
    void rejectedOrdersAreStored() throws Exception {
        long expiring = createHold(a1);
        Order expired = prepareOrder(alice, expiring);
        long paid = createHold(a2);
        Order stale = prepareOrder(alice, paid);
        prepareAndConfirm(alice, paid).andExpect(status().isCreated());
        clock.advance(VALIDITY);
        toss.reset();

        MvcResult notFound = expectProblem(mockMvc.perform(confirm(stale)), 404, "NOT_FOUND").andReturn();
        MvcResult holdExpired = expectProblem(mockMvc.perform(confirm(expired)), 409, "HOLD_EXPIRED").andReturn();
        // 만료된 선점을 해제하면 다시 처리할 때 404가 되지만 저장한 409를 준다.
        mockMvc.perform(HoldRequests.release(alice, expiring)).andExpect(status().isNoContent());

        assertSameResponse(mockMvc.perform(confirm(stale)).andReturn(), notFound);
        assertSameResponse(mockMvc.perform(confirm(expired)).andReturn(), holdExpired);
        assertThat(toss.confirms().callCount()).isZero();
    }

    @Test
    @DisplayName("R5: 저장한 응답이 있는 주문에 다른 결제 키나 다른 금액이 오면 400 INVALID_INPUT이고 아무것도 처리하지 않는다")
    void differentKeyOrAmountForStoredOrderIsInvalidInput() throws Exception {
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        String key = PaymentRequests.paymentKey(order.orderId());
        clock.advance(VALIDITY);
        MvcResult first = expectProblem(mockMvc.perform(confirm(order)), 409, "HOLD_EXPIRED").andReturn();

        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), key + "x", order.amount())), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), key.toUpperCase(), order.amount())), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), key, order.amount() + 1)), 400, "INVALID_INPUT");

        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);
        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("confirm_payment_key", key)
                .containsEntry("confirm_amount", order.amount())
                .containsEntry("response_status", 409);
    }

    @Test
    @DisplayName("R5: 검증 실패와 금액 불일치(400)는 저장하지 않아, 같은 주문 번호를 맞는 값으로 다시 보내면 처음 온 요청처럼 처리한다")
    void badRequestsAreNotStored() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);

        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), "키", order.amount())), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), "other-key", order.amount() + 1)), 400, "INVALID_INPUT");

        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("response_status", null);
        mockMvc.perform(confirm(order)).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("R5: 토스 승인 뒤 우리 쪽이 예외(500)로 끝나면 되돌려지고 저장하지 않아, 같은 주문 번호로 다시 보내면 예매가 하나 생기고 토스에서 두 번 승인되지 않는다")
    void unexpectedErrorAfterTossApprovalIsRetriedSafely() throws Exception {
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        toss.confirms().failNext();
        expectProblem(mockMvc.perform(confirm(order)), 500, "INTERNAL_ERROR");
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
        assertThat(toss.findApproval(order.orderId())).as("토스에서는 승인돼 있다").isPresent();

        mockMvc.perform(confirm(order)).andExpect(status().isCreated());

        ConfirmRequest expected = new ConfirmRequest(order.orderId(), PaymentRequests.paymentKey(order.orderId()), order.amount(),
                "confirm-" + order.orderId());
        assertThat(toss.confirms().requests()).containsExactly(expected, expected);
        assertThat(toss.confirms().processedCount()).as("같은 토스 멱등 키라 토스는 한 번만 승인").isEqualTo(1);
        assertThat(payments.countReservationsOf(hold)).isEqualTo(1);
        assertThat(payments.paymentStatusesOf(hold)).containsExactly("SUCCEEDED");
    }

    @Test
    @DisplayName("R5: 승인 결과를 모름(가짜 토스의 '토스에서는 승인됨, 응답 못 받음', 502)으로 끝난 주문을 같은 주문 번호로 다시 보내면 같은 토스 멱등 키로 다시 부르고 예매가 하나 생긴다")
    void unknownResultIsRetriedWithTheSameTossKey() throws Exception {
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        toss.confirms().unknownNext(true);
        expectProblem(mockMvc.perform(confirm(order)), 502, "PAYMENT_GATEWAY_ERROR");
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", null);
        assertThat(holds.holdStatus(hold)).isEqualTo("ACTIVE");

        MvcResult again = mockMvc.perform(confirm(order)).andExpect(status().isCreated()).andReturn();

        assertThat(toss.confirms().requests()).extracting(ConfirmRequest::idempotencyKey)
                .containsExactly("confirm-" + order.orderId(), "confirm-" + order.orderId());
        assertThat(toss.confirms().processedCount()).isEqualTo(1);
        assertThat(payments.countReservationsOf(hold)).isEqualTo(1);
        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), again);
        assertThat(toss.confirms().callCount()).as("201을 저장한 뒤에는 부르지 않는다").isEqualTo(2);
    }

    @Test
    @DisplayName("R5: 토스에서도 처리 안 된 결과 모름(502) 뒤 다시 보내도 처음 온 요청처럼 처리해 201이다")
    void unknownWithoutProcessingIsRetried() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);
        toss.confirms().unknownNext(false);
        expectProblem(mockMvc.perform(confirm(order)), 502, "PAYMENT_GATEWAY_ERROR");

        mockMvc.perform(confirm(order)).andExpect(status().isCreated());

        assertThat(toss.confirms().processedCount()).isEqualTo(1);
        assertThat(payments.countReservationsOf(hold)).isEqualTo(1);
    }

    @Test
    @DisplayName("R5: 결과 모름(502) 뒤 다시 보내기 전에 선점이 만료되면 409 HOLD_EXPIRED이고 토스를 부르지 않는다(토스에서 승인된 결제는 주문 정리가 취소한다)")
    void retryAfterExpiryIsRejected() throws Exception {
        long hold = createHold(a1);
        Order order = prepareOrder(alice, hold);
        toss.confirms().unknownNext(true);
        expectProblem(mockMvc.perform(confirm(order)), 502, "PAYMENT_GATEWAY_ERROR");
        clock.advance(VALIDITY);

        expectProblem(mockMvc.perform(confirm(order)), 409, "HOLD_EXPIRED");

        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(payments.paymentOfOrder(order.orderId())).containsEntry("status", "READY").containsEntry("response_status", 409);
        assertThat(payments.countReservations()).isZero();
    }

    @Test
    @DisplayName("R5: 승인된 결제의 예매를 취소(R9)한 뒤 같은 주문 번호로 다시 승인을 요청하면 저장한 201을 그대로 주고, 예매가 다시 생기거나 좌석이 팔리지 않는다")
    void sameOrderAfterCancellationReturnsStoredApproval() throws Exception {
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        MvcResult first = mockMvc.perform(confirm(order)).andExpect(status().isCreated()).andReturn();
        long reservation = PaymentRequests.reservationId(first);
        mockMvc.perform(ReservationRequests.cancel(alice, reservation)).andExpect(status().isNoContent());

        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);

        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(toss.cancels().callCount()).isEqualTo(1);
        assertThat(payments.countReservations()).isEqualTo(1);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
    }

    @Test
    @DisplayName("R5: 승인된 결제의 예매를 선물(R10)한 뒤 같은 주문 번호로 다시 승인을 요청하면 저장한 201을 그대로 주고, 예매는 받는 사람의 것 그대로다")
    void sameOrderAfterGiftReturnsStoredApproval() throws Exception {
        long carol = testUsers.create("carol", "carol-password", "캐롤");
        long hold = createHold(a1, a2);
        Order order = prepareOrder(alice, hold);
        MvcResult first = mockMvc.perform(confirm(order)).andExpect(status().isCreated()).andReturn();
        long reservation = PaymentRequests.reservationId(first);
        mockMvc.perform(ReservationRequests.gift(alice, reservation, "캐롤")).andExpect(status().isNoContent());

        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);

        assertThat(toss.confirms().callCount()).isEqualTo(1);
        assertThat(payments.countReservations()).isEqualTo(1);
        assertThat(payments.countPayments()).isEqualTo(1);
        assertThat(payments.reservationOwner(reservation)).isEqualTo(carol);
        assertThat(payments.paymentUserOfReservation(reservation)).isEqualTo(alice);
        assertThat(holds.seatStatus(a1)).isEqualTo("SOLD");
    }

    @Test
    @DisplayName("R5: 저장한 응답 확인(오류 표 3번)은 요청 검증(2번) 뒤, 선점 확인(4번) 앞이다")
    void storedResponseSitsBetweenValidationAndHoldCheck() throws Exception {
        long hold = createHold(a3);
        Order order = prepareOrder(alice, hold);
        MvcResult first = mockMvc.perform(confirm(order)).andExpect(status().isCreated()).andReturn();

        // 2번이 3번보다 먼저: 저장한 응답이 있는 주문이어도 형식이 틀리면 400
        expectProblem(mockMvc.perform(confirm(alice, order.orderId(), "k k", order.amount())), 400, "INVALID_INPUT");
        // 3번이 4번보다 먼저: 다시 처리하면 선점이 PAID라 404지만 저장한 201을 준다(위 sameOrderTwice와 같다)
        assertSameResponse(mockMvc.perform(confirm(order)).andReturn(), first);
        assertThat(toss.confirms().callCount()).isEqualTo(1);
    }

    private long createHold(long... seatIds) throws Exception {
        return holdId(mockMvc.perform(hold(alice, performance, seatIds)).andExpect(status().isCreated()).andReturn());
    }

    /** 같은 응답: 상태 코드, Content-Type, 본문 문자열(UTF-8)이 모두 같다. */
    private static void assertSameResponse(MvcResult actual, MvcResult expected) throws Exception {
        assertThat(actual.getResponse().getStatus()).as("상태 코드").isEqualTo(expected.getResponse().getStatus());
        assertThat(actual.getResponse().getContentType()).as("Content-Type").isEqualTo(expected.getResponse().getContentType());
        assertThat(actual.getResponse().getContentAsString(StandardCharsets.UTF_8)).as("본문")
                .isEqualTo(expected.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }
}
