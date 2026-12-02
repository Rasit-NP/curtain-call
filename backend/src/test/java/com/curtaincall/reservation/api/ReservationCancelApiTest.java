package com.curtaincall.reservation.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.gift;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.payment.domain.TossPayments.CancelRequest;
import com.curtaincall.support.AuthRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.ReservationRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestTokens;

/**
 * 예매 취소 API(spec 6.13)와 R9. 공연 시작 20분 전까지 예매 전체를 취소하고 결제 금액 전액을 환불(토스 결제 취소)한다. 승인되면 예매 CANCELED(+취소 시각),
 * 좌석 AVAILABLE, 결제 REFUNDED이고 선점은 PAID 그대로다(spec 2.3). 오류 검사 순서는 401 → 400 → 404 → 이미 취소함(204) → 409 PERFORMANCE_STARTED
 * → 409 CANCEL_DEADLINE_PASSED → 402 REFUND_FAILED다.
 *
 * <p>경계는 R3·R7처럼 '1초 전'과 '같은 시각'이다. 19:00(한국 시간) 공연이면 18:39:59까지 취소할 수 있고 18:40:00부터 18:59:59까지는 CANCEL_DEADLINE_PASSED,
 * 19:00:00부터는 PERFORMANCE_STARTED다(시작한 공연의 취소는 {@code StartedPerformanceApiTest}의 R7 행). 동시에 오는 요청은 {@code ReservationCancelConcurrencyTest}가 본다.
 * 예매는 결제 API로 만든다(선점 → 결제 승인). 결과는 응답과 DB 최종 상태로 함께 확인한다.
 */
class ReservationCancelApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. 시계의 기본 시각(2026-12-01T10:00:00Z)보다 뒤다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R9: 시작 20분 전부터는 앱으로 취소할 수 없다(18:40:00). 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Instant DEADLINE = STARTS_AT.minus(Duration.ofMinutes(20));
    private static final int PRICE = 30000;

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
    private long performance;
    private long a1;
    private long a2;
    private long a3;
    private long a4;
    private long a5;

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password");
        bob = testUsers.create("bob", "bob-password", "Bob");
        long venue = performances.createVenue("취소홀");
        performance = performances.createPerformance("취소 공연", venue, STARTS_AT, PRICE);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
        a4 = performances.addSeat(performance, "A", 4, 1, 4);
        a5 = performances.addSeat(performance, "A", 5, 1, 5);
    }

    @Test
    @DisplayName("R9: 토스 결제의 예매를 시작 20분 1초 전에 취소하면 204이고, 그 결제의 paymentKey로 토스 결제 취소(전액, 금액 없음, 토스 멱등 키 cancel-{결제 id})를 한 번 부르며 "
            + "예매는 내 예매에서 빠지고 좌석은 AVAILABLE, 결제는 REFUNDED다")
    void cancelOneSecondBeforeDeadline() throws Exception {
        long reservation = reserve(alice, a1, a2);
        long hold = holdOf(reservation);
        Instant canceledAt = DEADLINE.minusSeconds(1);
        clock.setInstant(canceledAt);

        mockMvc.perform(cancel(alice, reservation))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        mockMvc.perform(reservations(alice))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.reservationCanceledAt(reservation).toInstant()).isEqualTo(canceledAt);
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
        for (long seat : new long[] {a1, a2}) {
            assertThat(holds.seatStatus(seat)).as("좌석 " + seat).isEqualTo("AVAILABLE");
            assertThat(holds.seatHoldId(seat)).as("좌석 " + seat).isNull();
        }
        // 선점은 PAID 그대로이고, 취소한 예매는 지우지 않는다(좌석 목록·예매번호도 남는다).
        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
        assertThat(payments.reservationSeatIds(reservation)).containsExactly(a1, a2);
        assertThat(payments.reservationNumber(reservation)).isNotBlank();
        assertThat(toss.cancels().callCount()).isEqualTo(1);
        assertThat(toss.cancels().requests()).containsExactly(expectedTossCancel(reservation));
    }

    @Test
    @DisplayName("R9: 취소로 풀린 좌석은 곧바로 다른 사용자가 선점할 수 있다(201)")
    void canceledSeatsCanBeHeldRightAway() throws Exception {
        long reservation = reserve(alice, a1, a2);

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/performances/{performanceId}", performance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats[0:2].status", contains("AVAILABLE", "AVAILABLE")));
        long bobsHold = holdId(mockMvc.perform(hold(bob, performance, a1, a2)).andExpect(status().isCreated()).andReturn());
        // 다시 팔 수도 있다: 좌석 하나는 취소하지 않은 예매 하나에만 들어간다(spec 2.1).
        long bobsReservation = reservationId(prepareAndConfirm(bob, bobsHold).andExpect(status().isCreated()).andReturn());
        assertThat(payments.reservationSeatIds(bobsReservation)).containsExactly(a1, a2);
        assertThat(holds.seatStatus(a1)).isEqualTo("SOLD");
        assertThat(payments.reservationSeatIds(reservation)).containsExactly(a1, a2);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
    }

    @ParameterizedTest(name = "마감 {0}초 뒤")
    @ValueSource(longs = {0, 1199})
    @DisplayName("R9: 시작 20분 전과 같은 시각과 시작 1초 전의 취소는 409 CANCEL_DEADLINE_PASSED이고, 토스 결제 취소를 부르지 않으며 예매·좌석·결제는 그대로다")
    void cancelIsRejectedFromDeadlineUntilStart(long secondsAfterDeadline) throws Exception {
        long reservation = reserve(alice, a1, a2);
        clock.setInstant(DEADLINE.plusSeconds(secondsAfterDeadline));

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 409, "CANCEL_DEADLINE_PASSED")
                .andExpect(jsonPath("$.detail").value("공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다."));

        assertThat(toss.cancels().callCount()).isZero();
        assertNotCanceled(reservation, a1, a2);
    }

    @Test
    @DisplayName("R9: 토스가 결제 취소를 거절하면 402 REFUND_FAILED이고 예매·좌석·결제는 그대로이며(내 예매에 남고 좌석은 SOLD), 다시 취소하면 새 토스 멱등 키로 보내 승인될 수 있다")
    void declinedRefundKeepsReservationAndCanBeRetried() throws Exception {
        long reservation = reserve(alice, a1, a2);
        toss.cancels().declineNext();

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 402, "REFUND_FAILED");

        assertThat(toss.cancels().callCount()).isEqualTo(1);
        assertNotCanceled(reservation, a1, a2);

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        assertThat(toss.cancels().callCount()).isEqualTo(2);
        // 거절 뒤에는 새 토스 멱등 키로 보낸다. 같은 키면 토스가 처음 거절을 되풀이할 수 있다(결정 0582).
        Object paymentId = payments.paymentRowOfReservation(reservation).get("id");
        assertThat(toss.cancels().requests()).extracting(CancelRequest::idempotencyKey)
                .containsExactly("cancel-" + paymentId, "cancel-" + paymentId + "-2");
        assertThat(toss.cancels().processedCount()).isEqualTo(2);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("R9: 토스 결제 취소 뒤 우리 쪽이 예상하지 못한 오류로 끝나면 500이고 되돌려져 예매·좌석·결제는 그대로다")
    void unexpectedRefundErrorRollsBack() throws Exception {
        long reservation = reserve(alice, a1, a2);
        toss.cancels().failNext();

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 500, "INTERNAL_ERROR");

        assertThat(toss.cancels().callCount()).isEqualTo(1);
        assertNotCanceled(reservation, a1, a2);
        // 되돌려졌으므로 다시 취소할 수 있다(spec 6.7.3).
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("R9: 이미 취소한 예매를 다시 취소하면 토스 결제 취소를 부르지 않고 204다(그 뒤 마감이 지났거나 공연이 시작했어도)")
    void cancelingCanceledReservationIsNoContentWithoutRefund() throws Exception {
        long reservation = reserve(alice, a1, a2);
        Instant canceledAt = clock.instant();
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        // 풀린 좌석을 다른 사용자가 잡았다. 다시 취소해도 그 좌석을 건드리지 않는다.
        long bobsHold = holdId(mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated()).andReturn());

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        clock.setInstant(DEADLINE);
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        assertThat(toss.cancels().callCount()).isEqualTo(1);
        assertThat(payments.reservationCanceledAt(reservation).toInstant()).isEqualTo(canceledAt);
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
        assertThat(holds.seatStatus(a1)).isEqualTo("HELD");
        assertThat(holds.seatHoldId(a1)).isEqualTo(bobsHold);
        assertThat(holds.seatStatus(a2)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("R9: reservationId가 정수가 아니면 400 INVALID_INPUT, 없는 예매와 다른 사용자의 예매는 404 NOT_FOUND이고, 토스 결제 취소를 부르지 않으며 다른 사용자의 예매는 그대로다")
    void invalidMissingAndOthersReservations() throws Exception {
        long bobs = reserve(bob, a1, a2);

        expectProblem(mockMvc.perform(post("/api/reservations/{reservationId}/cancel", "abc").with(AuthRequests.asUser(alice))),
                400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(post("/api/reservations/{reservationId}/cancel", "1.5").with(AuthRequests.asUser(alice))),
                400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(cancel(alice, bobs + 1000)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(cancel(alice, bobs)), 404, "NOT_FOUND");

        assertThat(toss.cancels().callCount()).isZero();
        assertNotCanceled(bobs, a1, a2);
        mockMvc.perform(reservations(bob)).andExpect(jsonPath("$[*].id", contains(asInt(bobs))));
    }

    @Test
    @DisplayName("R9: 오류 검사 순서는 404 → 이미 취소함(204) → 409 PERFORMANCE_STARTED → 409 CANCEL_DEADLINE_PASSED → 402 REFUND_FAILED다"
            + "(다른 사용자의 예매는 시작한 공연이어도 404, 마감이 지났으면 토스 결제 취소가 거절할 차례여도 409)")
    void errorOrder() throws Exception {
        long bobs = reserve(bob, a1);
        long alices = reserve(alice, a2);
        long alicesCanceled = reserve(alice, a3);
        mockMvc.perform(cancel(alice, alicesCanceled)).andExpect(status().isNoContent());
        int refundsBefore = toss.cancels().callCount();

        // 마감이 지났으면 토스 결제 취소가 거절할 차례여도 409 CANCEL_DEADLINE_PASSED다(토스 결제 취소를 부르지 않는다).
        clock.setInstant(DEADLINE);
        toss.cancels().declineNext();
        expectProblem(mockMvc.perform(cancel(alice, alices)), 409, "CANCEL_DEADLINE_PASSED");
        // 시작한 공연은 마감도 지났지만 PERFORMANCE_STARTED가 먼저다.
        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(cancel(alice, alices)), 409, "PERFORMANCE_STARTED");
        // 다른 사용자의 예매는 시작한 공연이어도 404, 이미 취소한 예매는 시작한 공연이어도 204다.
        expectProblem(mockMvc.perform(cancel(alice, bobs)), 404, "NOT_FOUND");
        mockMvc.perform(cancel(alice, alicesCanceled)).andExpect(status().isNoContent());

        assertThat(toss.cancels().callCount()).isEqualTo(refundsBefore);
        assertNotCanceled(alices, a2);
        assertNotCanceled(bobs, a1);
    }

    @Test
    @DisplayName("R2: 예매 4석을 취소하면 그 좌석은 보유 좌석 수에서 빠져 같은 공연에 다시 4석을 선점할 수 있다. 환불이 거절된 예매는 그대로 센다")
    void canceledReservationLeavesHoldLimit() throws Exception {
        long reservation = reserve(alice, a1, a2, a3, a4);
        toss.cancels().declineNext();
        expectProblem(mockMvc.perform(cancel(alice, reservation)), 402, "REFUND_FAILED");

        expectProblem(mockMvc.perform(hold(alice, performance, a5)), 409, "HOLD_LIMIT_EXCEEDED");

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        mockMvc.perform(hold(alice, performance, a1, a2, a3, a5)).andExpect(status().isCreated());
        assertThat(holds.heldSeatIds(performance)).containsExactly(a1, a2, a3, a5);
    }

    @Test
    @DisplayName("R6: 유효한 토큰이면 예매 상세·예매 취소를 쓸 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED이고 취소되지 않는다)")
    void validTokenCanReadAndCancel() throws Exception {
        long reservation = reserve(alice, a1, a2);
        String token = TestTokens.sign(jwtEncoder, alice, clock.instant(), clock.instant().plus(Duration.ofHours(1)));

        expectProblem(mockMvc.perform(get("/api/reservations/{reservationId}", reservation)), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(post("/api/reservations/{reservationId}/cancel", reservation)), 401, "AUTH_REQUIRED");
        assertThat(toss.cancels().callCount()).isZero();
        assertNotCanceled(reservation, a1, a2);

        mockMvc.perform(get("/api/reservations/{reservationId}", reservation).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reservation));
        mockMvc.perform(post("/api/reservations/{reservationId}/cancel", reservation).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isNoContent());
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
    }

    @Test
    @DisplayName("R10: 선물받은 토스 결제 예매를 받는 사람이 시작 20분 1초 전에 취소하면 204이고, 결제한 사람(보낸 사람)의 결제(paymentKey)로 토스 결제 취소를 한 번 부르며 그 결제가 REFUNDED다")
    void recipientCancelsGiftedReservationAndPayerIsRefunded() throws Exception {
        long reservation = reserve(alice, a1, a2);
        long hold = holdOf(reservation);
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());
        Instant canceledAt = DEADLINE.minusSeconds(1);
        clock.setInstant(canceledAt);

        mockMvc.perform(cancel(bob, reservation)).andExpect(status().isNoContent());

        assertThat(toss.cancels().callCount()).isEqualTo(1);
        assertThat(toss.cancels().requests()).containsExactly(expectedTossCancel(reservation));
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.reservationCanceledAt(reservation).toInstant()).isEqualTo(canceledAt);
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
        assertThat(payments.paymentUserOfReservation(reservation)).isEqualTo(alice);
        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
        assertThat(holds.seatStatus(a2)).isEqualTo("AVAILABLE");
        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
        mockMvc.perform(reservations(bob)).andExpect(content().json("[]", JsonCompareMode.STRICT));
        mockMvc.perform(reservations(alice)).andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    @Test
    @DisplayName("R9: 선물받은 예매의 취소도 마감이 같다(시작 20분 전과 같은 시각이면 409 CANCEL_DEADLINE_PASSED이고 토스 결제 취소를 부르지 않는다, #110)")
    void giftedReservationHasTheSameDeadline() throws Exception {
        long reservation = reserve(alice, a1, a2);
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());
        clock.setInstant(DEADLINE);

        expectProblem(mockMvc.perform(cancel(bob, reservation)), 409, "CANCEL_DEADLINE_PASSED");

        assertThat(toss.cancels().callCount()).isZero();
        assertNotCanceled(reservation, a1, a2);
    }

    @Test
    @DisplayName("R9: 선물한 예매를 보낸 사람이 취소하면 404 NOT_FOUND이고 토스 결제 취소를 부르지 않으며, 받는 사람의 예매는 그대로다(#110)")
    void senderCannotCancelGiftedReservation() throws Exception {
        long reservation = reserve(alice, a1, a2);
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 404, "NOT_FOUND");

        assertThat(toss.cancels().callCount()).isZero();
        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertNotCanceled(reservation, a1, a2);
    }

    @Test
    @DisplayName("R9: 토스 결제 취소의 결과를 모르면(토스에서 처리 안 됨) 502 PAYMENT_GATEWAY_ERROR이고 예매·좌석·결제는 그대로이며, 다시 취소하면 204가 된다")
    void unknownCancelWithoutProcessingIsRetried() throws Exception {
        long reservation = reserve(alice, a1, a2);
        clock.setInstant(DEADLINE.minusSeconds(60));
        toss.cancels().unknownNext(false);

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 502, "PAYMENT_GATEWAY_ERROR");

        assertNotCanceled(reservation, a1, a2);
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        assertThat(toss.cancels().requests()).containsExactly(expectedTossCancel(reservation), expectedTossCancel(reservation));
        assertThat(toss.cancels().processedCount()).isEqualTo(1);
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
    }

    @Test
    @DisplayName("R9: 토스 결제 취소의 결과를 모르면(토스에서는 취소됨) 502이고 예매는 그대로이며, 다시 취소하면 같은 토스 멱등 키로 불러 토스의 처음 취소로 맞춰져 204가 된다")
    void unknownCancelAfterProcessingIsReconciled() throws Exception {
        long reservation = reserve(alice, a1, a2);
        clock.setInstant(DEADLINE.minusSeconds(60));
        toss.cancels().unknownNext(true);

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 502, "PAYMENT_GATEWAY_ERROR");
        assertNotCanceled(reservation, a1, a2);

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        assertThat(toss.cancels().callCount()).isEqualTo(2);
        assertThat(toss.cancels().processedCount()).as("토스에서는 한 번만 취소").isEqualTo(1);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("REFUNDED");
    }

    @Test
    @DisplayName("R9: 토스에서 이미 취소된 결제(앞선 취소가 토스에서 끝났는데 우리 저장이 되돌려짐)를 다시 취소하면 환불 승인으로 보고 204다")
    void alreadyCanceledInTossIsApproved() throws Exception {
        long reservation = reserve(alice, a1, a2);
        clock.setInstant(DEADLINE.minusSeconds(60));
        toss.cancels().failNext();
        expectProblem(mockMvc.perform(cancel(alice, reservation)), 500, "INTERNAL_ERROR");
        assertNotCanceled(reservation, a1, a2);

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        assertThat(toss.cancels().processedCount()).isEqualTo(1);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(holds.seatStatus(a1)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("R9: 예전 결제(토스로 바꾸기 전, orderId·paymentKey 없음)의 예매를 취소하면 토스를 부르지 않고 204이며 결제는 REFUNDED다. 받은 사람이 취소해도 같다")
    void legacyPaymentIsRefundedWithoutToss() throws Exception {
        long legacy = legacyReservation(alice, a3, a4);
        long gifted = legacyReservation(alice, a5);
        mockMvc.perform(gift(alice, gifted, "Bob")).andExpect(status().isNoContent());
        clock.setInstant(DEADLINE.minusSeconds(60));

        mockMvc.perform(cancel(alice, legacy)).andExpect(status().isNoContent());
        mockMvc.perform(cancel(bob, gifted)).andExpect(status().isNoContent());

        assertThat(toss.cancels().callCount()).isZero();
        assertThat(payments.reservationStatus(legacy)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(legacy)).isEqualTo("REFUNDED");
        assertThat(payments.paymentStatusOfReservation(gifted)).isEqualTo("REFUNDED");
        assertThat(payments.paymentUserOfReservation(gifted)).isEqualTo(alice);
        for (long seat : new long[] {a3, a4, a5}) {
            assertThat(holds.seatStatus(seat)).as("좌석 " + seat).isEqualTo("AVAILABLE");
        }
    }

    @Test
    @DisplayName("예전 예매(예전 결제)도 내 예매·예매 상세에 지금처럼 나오고 선물할 수 있다")
    void legacyReservationIsListedAndGiftable() throws Exception {
        long legacy = legacyReservation(alice, a3);

        mockMvc.perform(reservations(alice)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(asInt(legacy)));
        mockMvc.perform(ReservationRequests.detail(alice, legacy)).andExpect(status().isOk())
                .andExpect(jsonPath("$.cancellation").value("AVAILABLE"));
        mockMvc.perform(gift(alice, legacy, "Bob")).andExpect(status().isNoContent());
        mockMvc.perform(reservations(bob)).andExpect(jsonPath("$[0].giftedBy").isString());
    }

    /** 예매 취소가 그 예매의 토스 결제에 보내는 결제 취소 요청(spec 6.7.3): 승인한 결제 키, 사유 '예매 취소', 토스 멱등 키 cancel-{결제 id}. */
    private CancelRequest expectedTossCancel(long reservation) {
        Map<String, Object> payment = payments.paymentRowOfReservation(reservation);
        String paymentKey = (String) payment.get("payment_key");
        assertThat(paymentKey).as("토스 결제의 예매").startsWith("fake_");
        return new CancelRequest(paymentKey, "예매 취소", "cancel-" + payment.get("id"));
    }

    /**
     * 토스로 바꾸기 전에 모의 결제로 만든 예매(예전 예매)를 SQL로 만든다: 결제한 선점(PAID), 예매(CONFIRMED), 판매된 좌석, 주문 번호·결제 키가 없는 SUCCEEDED 결제.
     * 직전 배포의 백엔드가 만든 예매와 같은 모양이다.
     */
    private long legacyReservation(long userId, long... seats) {
        Instant at = clock.instant();
        long hold = holds.insertHold(userId, performance, "PAID", at, at.plusSeconds(300));
        long reservation = payments.insertReservation(userId, performance, hold, PRICE * (long) seats.length, at);
        for (long seat : seats) {
            payments.insertReservationSeat(reservation, seat);
            holds.updateSeat(seat, "SOLD", null);
        }
        payments.insertPayment(userId, hold, PRICE * (long) seats.length, "SUCCEEDED", reservation, at);
        return reservation;
    }

    /** 예매·좌석·결제가 그대로다: 예매 CONFIRMED(취소 시각 없음)이고 내 예매에 남으며, 좌석은 SOLD, 결제는 SUCCEEDED다. */
    private void assertNotCanceled(long reservation, long... seats) throws Exception {
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
        assertThat(payments.reservationCanceledAt(reservation)).isNull();
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("SUCCEEDED");
        for (long seat : seats) {
            assertThat(holds.seatStatus(seat)).as("좌석 " + seat).isEqualTo("SOLD");
        }
        long owner = ((Number) payments.reservation(reservation).get("user_id")).longValue();
        mockMvc.perform(reservations(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + reservation + ")]").isNotEmpty());
    }

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    private long holdOf(long reservation) {
        return ((Number) payments.reservation(reservation).get("hold_id")).longValue();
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
