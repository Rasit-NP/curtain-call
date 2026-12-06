package com.curtaincall.reservation.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.cancelSeats;
import static com.curtaincall.support.ReservationRequests.cancelWithBody;
import static com.curtaincall.support.ReservationRequests.detail;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static com.curtaincall.support.ReservationRequests.giftWithBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.payment.domain.TossPayments.CancelRequest;
import com.curtaincall.payment.infra.FakeTossPayments.CancelOutcome;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 좌석 골라 선물하기(Issue #166, R9·R10·R2, spec 2.1~2.3, 6.7.3, 6.13~6.15, 결정 0660~0664). 선물할 좌석을 고르면 예매를 나누고(나눠 선물),
 * 나뉜 예매를 취소하면 그 예매의 금액만 토스에서 일부 취소한다. 결제는 가짜 토스로 하고, 가짜 토스는 결제마다 남은 금액을 토스 문서대로 판정한다(설계 메모 0670).
 *
 * <p>예시는 명세(R9·R10)와 같다: A(Alice)가 19:00(한국 시간) 공연의 A1~A4(120,000원)를 결제하고 A3·A4를 B(바다)에게 선물한다.
 * 동시에 오는 요청은 {@code ReservationSplitGiftConcurrencyTest}, 좌석 목록이 없는 요청(지금 화면)은 기존 {@code ReservationGiftApiTest}·{@code ReservationCancelApiTest}가 본다.
 */
class ReservationSplitGiftApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. 결제 시각(시계 기본값 2026-12-01T10:00:00Z, 한국 날짜 12월 1일)보다 뒤다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R9의 취소 마감(시작 20분 전). 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Instant DEADLINE = STARTS_AT.minus(Duration.ofMinutes(20));
    /** 한국 시간 18:00(취소 예시의 시각). */
    private static final Instant AT_18 = STARTS_AT.minus(Duration.ofHours(1));
    private static final long PRICE = 30000;
    private static final int SEATS = 8;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    private long alice;
    private long bada;
    private long carol;
    private long performance;
    /** 좌석 A1~A8. seat[n]이 An이다(seat[0]은 쓰지 않는다). */
    private final long[] seat = new long[SEATS + 1];
    private long otherSeat;

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        carol = testUsers.create("carol", "carol-password", "캐롤");
        long venue = performances.createVenue("나눠선물홀");
        performance = performances.createPerformance("나눠 선물 공연", venue, STARTS_AT, (int) PRICE);
        for (int n = 1; n <= SEATS; n++) {
            seat[n] = performances.addSeat(performance, "A", n, 1, n);
        }
        long other = performances.createPerformance("다른 공연", venue, STARTS_AT.plus(Duration.ofDays(1)), (int) PRICE);
        otherSeat = performances.addSeat(other, "A", 1, 1, 1);
    }

    // ---- 나눠 선물(R10, spec 6.15) ----

    @Test
    @DisplayName("R10: A1~A4 예매에서 A3·A4를 고르면 받는 사람의 새 예매(새 예매번호, 60,000원, 'Alice님이 보낸 선물')가 생기고 내 예매는 A1·A2(60,000원, 번호 그대로)로 남는다. "
            + "좌석·선점·결제는 그대로이고 토스를 부르지 않는다")
    void splitGiftCreatesRecipientReservation() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        Instant paidAt = clock.instant();
        Map<String, Object> before = payments.reservation(original);
        Map<String, Object> paymentBefore = payments.paymentRowOfReservation(original);
        long paymentId = payments.paymentIdOfReservation(original);
        toss.clearCalls();
        // 한국 시간으로 결제한 날(12월 1일)과 다른 날에 선물한다. 새 예매번호의 날짜는 결제한 날짜다(spec 2.1).
        Instant giftedAt = STARTS_AT.minus(Duration.ofHours(2));
        clock.setInstant(giftedAt);

        mockMvc.perform(giftSeats(alice, original, "바다", seat[4], seat[3]))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        long split = onlyReservationOf(bada);
        assertThat(split).isNotEqualTo(original);
        Map<String, Object> splitRow = payments.reservation(split);
        assertThat(splitRow.get("user_id")).isEqualTo(bada);
        assertThat(splitRow.get("gifted_by_user_id")).isEqualTo(alice);
        assertThat(((java.sql.Timestamp) splitRow.get("gifted_at")).toInstant()).isEqualTo(giftedAt);
        assertThat(splitRow.get("amount")).isEqualTo(2 * PRICE);
        assertThat(splitRow.get("status")).isEqualTo("CONFIRMED");
        assertThat(splitRow.get("hold_id")).isEqualTo(before.get("hold_id"));
        assertThat(splitRow.get("performance_id")).isEqualTo(performance);
        assertThat(((java.sql.Timestamp) splitRow.get("reserved_at")).toInstant()).isEqualTo(paidAt);
        assertThat((String) splitRow.get("reservation_number")).startsWith("2026-1201-").isNotEqualTo(before.get("reservation_number"));
        assertThat(payments.reservationSeatIds(split)).containsExactly(seat[3], seat[4]);
        assertThat(payments.reservationSplit(split)).containsEntry("payment_id", paymentId).containsEntry("split_from_reservation_id", original)
                .containsEntry("cancel_declines", 0);

        Map<String, Object> after = payments.reservation(original);
        assertThat(after.get("amount")).isEqualTo(2 * PRICE);
        assertThat(payments.reservationSeatIds(original)).containsExactly(seat[1], seat[2]);
        for (String unchanged : new String[] {"user_id", "reservation_number", "reserved_at", "status", "gifted_by_user_id", "gifted_at", "hold_id"}) {
            assertThat(after.get(unchanged)).as(unchanged).isEqualTo(before.get(unchanged));
        }
        assertThat(payments.reservationSplit(original).get("split_from_reservation_id")).isNull();
        for (int n = 1; n <= 4; n++) {
            assertThat(holds.seatStatus(seat[n])).isEqualTo("SOLD");
        }
        assertThat(holds.holdStatus(holdOf(original))).isEqualTo("PAID");
        assertThat(payments.paymentRowOfReservation(original)).isEqualTo(paymentBefore);
        assertThat(toss.confirms().callCount() + toss.cancels().callCount() + toss.lookups().callCount()).isZero();

        mockMvc.perform(reservations(bada))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(split))))
                .andExpect(jsonPath("$[0].giftedBy").value("Alice"))
                .andExpect(jsonPath("$[0].seats[*].id", contains(asInt(seat[3]), asInt(seat[4]))))
                .andExpect(jsonPath("$[0].amount").value(2 * PRICE))
                .andExpect(jsonPath("$[0].reservedAt").value(paidAt.toString()))
                .andExpect(jsonPath("$[0].splittable").value(true));
        mockMvc.perform(reservations(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(original))))
                .andExpect(jsonPath("$[0].giftedBy").doesNotExist())
                .andExpect(jsonPath("$[0].seats[*].id", contains(asInt(seat[1]), asInt(seat[2]))))
                .andExpect(jsonPath("$[0].amount").value(2 * PRICE));
        mockMvc.perform(detail(bada, split))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationNumber").value(splitRow.get("reservation_number")))
                .andExpect(jsonPath("$.amount").value(2 * PRICE))
                .andExpect(jsonPath("$.giftedBy").value("Alice"))
                .andExpect(jsonPath("$.splittable").value(true));
        mockMvc.perform(detail(alice, original))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationNumber").value(before.get("reservation_number")))
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[1]), asInt(seat[2]))));
        mockMvc.perform(detail(alice, split)).andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("R10: 남은 좌석은 다시 골라 선물할 수 있고(A2를 캐롤에게), 모든 좌석을 고르면 통째 선물이라 새 예매 없이 주인이 바뀐다")
    void remainingSeatsCanBeGiftedAgainAndAllSeatsIsWholeGift() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());

        mockMvc.perform(giftSeats(alice, original, "캐롤", seat[2])).andExpect(status().isNoContent());
        long toCarol = onlyReservationOf(carol);
        assertThat(payments.reservationSeatIds(toCarol)).containsExactly(seat[2]);
        assertThat(payments.reservation(toCarol).get("amount")).isEqualTo(PRICE);
        assertThat(payments.reservationSplit(toCarol).get("split_from_reservation_id")).isEqualTo(original);
        assertThat(payments.reservation(original).get("amount")).isEqualTo(PRICE);

        int reservationsBefore = payments.countReservations();
        mockMvc.perform(giftSeats(alice, original, "캐롤", seat[1])).andExpect(status().isNoContent());
        assertThat(payments.countReservations()).as("모든 좌석(A1)을 골랐으므로 나누지 않는다").isEqualTo(reservationsBefore);
        assertThat(payments.reservationOwner(original)).isEqualTo(carol);
        assertThat(payments.reservationGiftedBy(original)).isEqualTo(alice);
        assertThat(payments.reservation(original).get("amount")).isEqualTo(PRICE);
        long paymentId = payments.paymentIdOfReservation(original);
        assertThat(payments.reservationIdsOfPayment(paymentId)).hasSize(3);
        assertThat(payments.reservationIdsOfPayment(paymentId).stream().mapToLong(id -> (long) payments.reservation(id).get("amount")).sum())
                .as("한 결제의 예매들의 금액 합은 결제 금액이다").isEqualTo(4 * PRICE);
    }

    @Test
    @DisplayName("R10: 같은 나눠 선물을 다시 보내면(응답을 받지 못해 다시 보냄) 다시 나누지 않고 204다. 받는 사람이 그 예매를 취소한 뒤에도, 공연이 시작한 뒤에도 같다")
    void sameSplitGiftAgainIsNoContent() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        int reservationsBefore = payments.countReservations();

        mockMvc.perform(giftSeats(alice, original, "바다", seat[4], seat[3])).andExpect(status().isNoContent());
        assertThat(payments.countReservations()).isEqualTo(reservationsBefore);
        assertThat(payments.reservationSeatIds(original)).containsExactly(seat[1], seat[2]);

        clock.setInstant(AT_18);
        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        clock.setInstant(STARTS_AT);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        assertThat(payments.countReservations()).isEqualTo(reservationsBefore);
    }

    @Test
    @DisplayName("R10: 모든 좌석을 담은 선물(통째 선물)을 같은 좌석으로 다시 보내면 204이고, 좌석 목록 없이 보내도 204다. 일부 좌석만 담아 다시 보내면 이제 받는 사람의 예매라 404다")
    void sameWholeGiftWithSeatsAgainIsNoContent() throws Exception {
        long original = reserve(alice, seat[1], seat[2]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[1], seat[2])).andExpect(status().isNoContent());
        assertThat(payments.reservationOwner(original)).isEqualTo(bada);

        mockMvc.perform(giftSeats(alice, original, "바다", seat[2], seat[1])).andExpect(status().isNoContent());
        mockMvc.perform(gift(alice, original, "바다")).andExpect(status().isNoContent());
        expectProblem(mockMvc.perform(giftSeats(alice, original, "바다", seat[1])), 404, "NOT_FOUND");
        assertThat(payments.countReservations()).isEqualTo(1);
        assertThat(payments.reservationOwner(original)).isEqualTo(bada);
    }

    @Test
    @DisplayName("R10: 나간 좌석이 섞인 선물은 409 RESERVATION_CHANGED다: 다른 받는 사람에게 같은 좌석, 일부만 겹치는 좌석, 다른 예매·다른 공연의 좌석, 없는 좌석. 아무것도 바뀌지 않는다")
    void seatsNotInReservationAreChanged() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        long another = reserve(carol, seat[5]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        int reservationsBefore = payments.countReservations();

        expectProblem(mockMvc.perform(giftSeats(alice, original, "캐롤", seat[3], seat[4])), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(giftSeats(alice, original, "바다", seat[2], seat[3])), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(giftSeats(alice, original, "바다", seat[1], seat[2], seat[3], seat[4])), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(giftSeats(alice, original, "캐롤", seat[1], seat[5])), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(giftSeats(alice, original, "캐롤", otherSeat)), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(giftSeats(alice, original, "캐롤", 99_999_999L)), 409, "RESERVATION_CHANGED");

        assertThat(payments.countReservations()).isEqualTo(reservationsBefore);
        assertThat(payments.reservationSeatIds(original)).containsExactly(seat[1], seat[2]);
        assertThat(payments.reservationOwner(original)).isEqualTo(alice);
        assertThat(payments.reservationOwner(another)).isEqualTo(carol);
    }

    @Test
    @DisplayName("R10: 일부 취소가 안 되는 결제(승인 응답 false)의 예매는 일부를 고르면 409 SPLIT_GIFT_NOT_ALLOWED이고, 모든 좌석을 고르면 통째 선물한다. "
            + "응답의 splittable은 false이고 선물받은 예매에도 같다. 값이 없는 결제(응답에 없음·예전 결제)는 나눌 수 있다")
    void splitGiftIsBlockedForNotPartialCancelablePayment() throws Exception {
        long blocked = reserveWithPartialCancelable(alice, false, seat[1], seat[2]);
        long paymentId = payments.paymentIdOfReservation(blocked);
        assertThat(payments.paymentCancelState(paymentId).get("partial_cancelable")).isEqualTo(false);
        mockMvc.perform(detail(alice, blocked)).andExpect(jsonPath("$.splittable").value(false));
        mockMvc.perform(reservations(alice)).andExpect(jsonPath("$[0].splittable").value(false));

        expectProblem(mockMvc.perform(giftSeats(alice, blocked, "바다", seat[2])), 409, "SPLIT_GIFT_NOT_ALLOWED");
        assertThat(payments.countReservations()).isEqualTo(1);
        assertThat(payments.reservationOwner(blocked)).isEqualTo(alice);

        mockMvc.perform(giftSeats(alice, blocked, "바다", seat[1], seat[2])).andExpect(status().isNoContent());
        assertThat(payments.reservationOwner(blocked)).isEqualTo(bada);
        mockMvc.perform(detail(bada, blocked)).andExpect(jsonPath("$.splittable").value(false));
        mockMvc.perform(reservations(bada)).andExpect(jsonPath("$[0].splittable").value(false));

        long unknown = reserveWithPartialCancelable(alice, null, seat[3], seat[4]);
        assertThat(payments.paymentCancelState(payments.paymentIdOfReservation(unknown)).get("partial_cancelable")).isNull();
        mockMvc.perform(detail(alice, unknown)).andExpect(jsonPath("$.splittable").value(true));
        mockMvc.perform(giftSeats(alice, unknown, "캐롤", seat[4])).andExpect(status().isNoContent());

        long cancelable = reserve(alice, seat[5], seat[6]);
        assertThat(payments.paymentCancelState(payments.paymentIdOfReservation(cancelable)).get("partial_cancelable")).isEqualTo(true);
    }

    @Test
    @DisplayName("R10: 오류 순서 — 시작 > 다시 선물 > 좌석 바뀜 > 나눌 수 없음 > 받는 사람 없음 > 나에게 > 4석 초과. 이미 선물함(204)은 시작보다 먼저다")
    void errorOrder() throws Exception {
        long blocked = reserveWithPartialCancelable(carol, false, seat[1], seat[2]);
        long original = reserve(alice, seat[3], seat[4], seat[5], seat[6]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[6])).andExpect(status().isNoContent());
        long received = onlyReservationOf(bada);

        // 나눌 수 없음(일부) + 받는 사람 없음·나에게 → 나눌 수 없음이 먼저
        expectProblem(mockMvc.perform(giftSeats(carol, blocked, "없는닉네임", seat[1])), 409, "SPLIT_GIFT_NOT_ALLOWED");
        expectProblem(mockMvc.perform(giftSeats(carol, blocked, "캐롤", seat[1])), 409, "SPLIT_GIFT_NOT_ALLOWED");
        // 좌석 바뀜 + 나눌 수 없음 → 좌석 바뀜이 먼저
        expectProblem(mockMvc.perform(giftSeats(carol, blocked, "바다", seat[1], seat[3])), 409, "RESERVATION_CHANGED");
        // 다시 선물 + 좌석 바뀜 → 다시 선물이 먼저(바다가 받은 예매를 지금 그 예매에 없는 좌석으로)
        expectProblem(mockMvc.perform(giftSeats(bada, received, "캐롤", seat[5])), 409, "REGIFT_NOT_ALLOWED");
        expectProblem(mockMvc.perform(giftSeats(bada, received, "캐롤", seat[6])), 409, "REGIFT_NOT_ALLOWED");
        // 받는 사람 없음 > 나에게
        expectProblem(mockMvc.perform(giftSeats(alice, original, "없는닉네임", seat[5])), 404, "RECIPIENT_NOT_FOUND");
        expectProblem(mockMvc.perform(giftSeats(alice, original, "Alice", seat[5])), 400, "GIFT_TO_SELF");

        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(giftSeats(bada, received, "캐롤", seat[5])), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(giftSeats(carol, blocked, "없는닉네임", seat[1], seat[3])), 409, "PERFORMANCE_STARTED");
        mockMvc.perform(giftSeats(alice, original, "바다", seat[6])).andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("R2·R10: 받는 사람의 4석은 고른 좌석 수로 센다. 바다가 2석을 선점하고 있으면 4석 예매에서 2석은 선물할 수 있고(4석), 3석은 409 HOLD_LIMIT_EXCEEDED(5석)다")
    void holdLimitCountsChosenSeats() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        createHold(bada, seat[5], seat[6]);

        expectProblem(mockMvc.perform(giftSeats(alice, original, "바다", seat[2], seat[3], seat[4])), 409, "HOLD_LIMIT_EXCEEDED");
        assertThat(payments.countReservations()).isEqualTo(1);

        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        expectProblem(mockMvc.perform(hold(bada, performance, seat[7])), 409, "HOLD_LIMIT_EXCEEDED");
        // 보낸 사람의 좌석에서는 빠진다(R2): 2석이 남아 2석을 더 선점할 수 있다.
        createHold(alice, seat[7], seat[8]);
    }

    @Test
    @DisplayName("R2: 나눠 선물한 좌석만 받는 사람의 수에 들고 보낸 사람의 수에서 빠진다. 4석 예매에서 2석을 받은 바다는 3석 선점이 409·2석은 201, 2석을 보낸 A는 3석이 409·2석은 201이다")
    void splitSeatsMoveBetweenHoldLimits() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(hold(bada, performance, seat[5], seat[6], seat[7])), 409, "HOLD_LIMIT_EXCEEDED");
        expectProblem(mockMvc.perform(hold(alice, performance, seat[5], seat[6], seat[7])), 409, "HOLD_LIMIT_EXCEEDED");
        mockMvc.perform(hold(bada, performance, seat[5], seat[6])).andExpect(status().isCreated());
        mockMvc.perform(hold(alice, performance, seat[7], seat[8])).andExpect(status().isCreated());
    }

    @Test
    @DisplayName("R5: 나눠 선물한 뒤 같은 주문 번호로 다시 승인을 요청해도 토스를 부르지 않고 저장한 201(결제할 때의 예매·좌석·금액)을 그대로 주며, 예매가 새로 생기거나 바뀌지 않는다")
    void storedConfirmResponseAfterSplit() throws Exception {
        long holdId = createHold(alice, seat[1], seat[2], seat[3], seat[4]);
        Order order = prepareOrder(alice, holdId);
        String first = mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long original = com.jayway.jsonpath.JsonPath.<Number>read(first, "$.reservation.id").longValue();
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        int reservationsBefore = payments.countReservations();
        toss.clearCalls();

        String again = mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();

        assertThat(again).isEqualTo(first);
        assertThat(com.jayway.jsonpath.JsonPath.<Number>read(again, "$.reservation.amount").longValue()).isEqualTo(4 * PRICE);
        assertThat(toss.confirms().callCount()).isZero();
        assertThat(payments.countReservations()).isEqualTo(reservationsBefore);
        assertThat(payments.reservationSeatIds(original)).containsExactly(seat[1], seat[2]);
    }

    @Test
    @DisplayName("R7·R10: 시작 1초 전과 취소 마감 시각에는 나눠 선물할 수 있고, 시작 시각에는 409 PERFORMANCE_STARTED이며 예매는 그대로이고 토스를 부르지 않는다")
    void splitGiftAroundStart() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        clock.setInstant(DEADLINE);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[4])).andExpect(status().isNoContent());
        clock.setInstant(STARTS_AT.minusSeconds(1));
        mockMvc.perform(giftSeats(alice, original, "캐롤", seat[3])).andExpect(status().isNoContent());
        toss.clearCalls();

        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(giftSeats(alice, original, "캐롤", seat[2])), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2])), 409, "PERFORMANCE_STARTED");
        assertThat(payments.reservationSeatIds(original)).containsExactly(seat[1], seat[2]);
        assertThat(payments.reservationStatus(original)).isEqualTo("CONFIRMED");
        assertThat(toss.cancels().callCount()).isZero();
    }

    @Test
    @DisplayName("R10: 같은 사람에게 두 번 나눠 선물하면(A3, 그다음 A4) 받는 사람의 예매가 따로 둘이고, 결제한 시각이 같아 내 예매에는 id 내림차순(나중에 나뉜 예매가 앞)으로 나온다")
    void twoSplitsToOneRecipientAreSeparate() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3])).andExpect(status().isNoContent());
        long first = onlyReservationOf(bada);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[4])).andExpect(status().isNoContent());

        String body = mockMvc.perform(reservations(bada)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].seats[0].id", contains(asInt(seat[4]), asInt(seat[3]))))
                .andExpect(jsonPath("$[*].amount", contains((int) PRICE, (int) PRICE)))
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = com.jayway.jsonpath.JsonPath.read(body, "$[*].id");
        assertThat(ids.get(1).longValue()).isEqualTo(first);
        assertThat(ids.get(0).longValue()).isGreaterThan(first);
        assertThat(payments.reservationNumber(ids.get(0).longValue())).isNotEqualTo(payments.reservationNumber(first));
    }

    @Test
    @DisplayName("예매번호: 나눠 선물로 생긴 예매의 번호는 결제한 시각의 한국 날짜로 시작한다(15:00Z 1초 전에 결제하면 그날, 15:00Z에 결제하면 다음 날). 원래 예매의 번호는 그대로다")
    void splitReservationNumberUsesPaymentDate() throws Exception {
        clock.setInstant(Instant.parse("2026-12-01T14:59:59Z"));
        long before = reserve(alice, seat[1], seat[2]);
        clock.setInstant(Instant.parse("2026-12-01T15:00:00Z"));
        long after = reserve(alice, seat[3], seat[4]);
        clock.setInstant(Instant.parse("2026-12-05T03:00:00Z"));

        mockMvc.perform(giftSeats(alice, before, "바다", seat[2])).andExpect(status().isNoContent());
        mockMvc.perform(giftSeats(alice, after, "캐롤", seat[4])).andExpect(status().isNoContent());

        assertThat(payments.reservationNumber(onlyReservationOf(bada))).startsWith("2026-1201-");
        assertThat(payments.reservationNumber(onlyReservationOf(carol))).startsWith("2026-1202-");
        assertThat(payments.reservationNumber(before)).startsWith("2026-1201-");
        assertThat(payments.reservationNumber(after)).startsWith("2026-1202-");
        assertThat(payments.reservationNumbers()).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("R9: 토스에서 이미 남은 금액이 0인 결제(다른 곳에서 전액 취소됨)의 예매 취소는 토스가 '이미 취소된 결제'로 답해 환불 승인(204)이다")
    void alreadyCanceledInTossIsApprovedForSplit() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        String paymentKey = paymentKeyOf(original);
        toss.cancel(new CancelRequest(paymentKey, "다른 곳에서 취소", "external-1"));
        toss.clearCalls();
        clock.setInstant(AT_18);

        mockMvc.perform(cancel(alice, original)).andExpect(status().isNoContent());
        assertThat(toss.cancelOutcomes()).extracting(CancelOutcome::code).containsExactly("ALREADY_CANCELED_PAYMENT");
        assertThat(payments.reservationStatus(original)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("SUCCEEDED");
    }

    @Test
    @DisplayName("R9: 토스에 남은 금액보다 큰 일부 취소는 토스가 거절해(NOT_CANCELABLE_AMOUNT) 402 REFUND_FAILED이고 예매·좌석은 그대로라, 한 결제의 환불 합계가 결제 금액을 넘지 않는다")
    void partialCancelOverBalanceIsRefundFailed() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        String paymentKey = paymentKeyOf(original);
        toss.cancel(new CancelRequest(paymentKey, "다른 곳에서 일부 취소", "external-1", 3 * PRICE));
        toss.clearCalls();
        clock.setInstant(AT_18);

        expectProblem(mockMvc.perform(cancel(bada, split)), 402, "REFUND_FAILED");
        assertThat(toss.cancelOutcomes()).extracting(CancelOutcome::code).containsExactly("NOT_CANCELABLE_AMOUNT");
        assertThat(toss.balance(paymentKey)).isEqualTo(PRICE);
        assertThat(payments.reservationStatus(split)).isEqualTo("CONFIRMED");
        assertThat(holds.seatStatus(seat[3])).isEqualTo("SOLD");
    }

    @ParameterizedTest(name = "seatIds {0}")
    @ValueSource(strings = {"[]", "[1,2,3,4,5]", "[0]", "[-1]", "[1,1]", "[1.5]", "[\"1\"]", "[null]", "1", "\"x\"", "{}"})
    @DisplayName("R10: seatIds가 배열이 아니거나 비었거나 5개 이상이거나 양의 정수가 아닌 값·같은 값이 있으면 선물·취소 모두 400 INVALID_INPUT이다")
    void invalidSeatIds(String seatIds) throws Exception {
        long original = reserve(alice, seat[1], seat[2]);
        expectProblem(mockMvc.perform(giftWithBody(alice, original, "{\"recipientNickname\":\"바다\",\"seatIds\":" + seatIds + "}")), 400, "INVALID_INPUT");
        clock.setInstant(AT_18);
        expectProblem(mockMvc.perform(cancelWithBody(alice, original, "{\"seatIds\":" + seatIds + "}")), 400, "INVALID_INPUT");
        assertThat(payments.reservationOwner(original)).isEqualTo(alice);
        assertThat(payments.reservationStatus(original)).isEqualTo("CONFIRMED");
        assertThat(toss.cancels().callCount()).isZero();
    }

    @Test
    @DisplayName("R10: seatIds가 null이면 지금처럼 모든 좌석이다(선물은 통째, 취소는 지금 좌석). 취소 본문이 올바른 JSON이 아니면 400이다")
    void nullSeatIdsIsCurrentBehavior() throws Exception {
        long toGift = reserve(alice, seat[1], seat[2]);
        mockMvc.perform(giftWithBody(alice, toGift, "{\"recipientNickname\":\"바다\",\"seatIds\":null}")).andExpect(status().isNoContent());
        assertThat(payments.reservationOwner(toGift)).isEqualTo(bada);

        long toCancel = reserve(alice, seat[3]);
        clock.setInstant(AT_18);
        expectProblem(mockMvc.perform(cancelWithBody(alice, toCancel, "{")), 400, "INVALID_INPUT");
        mockMvc.perform(cancelWithBody(alice, toCancel, "{\"seatIds\":null}")).andExpect(status().isNoContent());
        assertThat(payments.reservationStatus(toCancel)).isEqualTo("CANCELED");
    }

    // ---- 나뉜 예매의 취소(R9, spec 6.13, 6.7.3) ----

    @Test
    @DisplayName("R9: A가 A1·A2를, 바다가 A3·A4를 18:00에 각각 취소하면 A에게 60,000원씩 일부 취소된다(토스 멱등 키 cancel-{결제 id}·cancel-{결제 id}-r{예매 id}). "
            + "첫 취소 뒤 결제는 SUCCEEDED, 마지막 취소 뒤 REFUNDED이고 토스의 남은 금액은 0이다")
    void canceledSplitReservationsRefundTheirAmounts() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        long paymentId = payments.paymentIdOfReservation(original);
        String paymentKey = paymentKeyOf(original);
        clock.setInstant(AT_18);

        mockMvc.perform(cancelSeats(alice, original, seat[2], seat[1])).andExpect(status().isNoContent());
        assertThat(payments.reservationStatus(original)).isEqualTo("CANCELED");
        assertThat(payments.reservationStatus(split)).isEqualTo("CONFIRMED");
        assertThat(payments.paymentStatusOfReservation(split)).isEqualTo("SUCCEEDED");
        assertThat(holds.seatStatus(seat[1])).isEqualTo("AVAILABLE");
        assertThat(holds.seatStatus(seat[3])).isEqualTo("SOLD");
        assertThat(toss.balance(paymentKey)).isEqualTo(2 * PRICE);

        mockMvc.perform(cancelSeats(bada, split, seat[3], seat[4])).andExpect(status().isNoContent());
        assertThat(payments.reservationStatus(split)).isEqualTo("CANCELED");
        assertThat(payments.paymentStatusOfReservation(split)).isEqualTo("REFUNDED");
        assertThat(holds.seatStatus(seat[4])).isEqualTo("AVAILABLE");
        assertThat(toss.balance(paymentKey)).isZero();
        assertThat(toss.cancels().requests()).containsExactly(
                new CancelRequest(paymentKey, "예매 취소", "cancel-" + paymentId, 2 * PRICE),
                new CancelRequest(paymentKey, "예매 취소", "cancel-" + paymentId + "-r" + split, 2 * PRICE));
        assertThat(toss.cancelOutcomes()).extracting(CancelOutcome::code).containsExactly("PARTIAL_CANCELED", "CANCELED");
        assertThat(payments.paymentUserOfReservation(split)).as("환불은 결제한 사람(A)의 결제로").isEqualTo(alice);
    }

    @Test
    @DisplayName("R9: 나눠 선물로 생긴 예매를 먼저 취소해도 그 예매의 금액만 환불하고, 남은 예매를 취소할 때 결제가 REFUNDED가 된다. 좌석 목록 없는 취소(지금 화면)도 같다")
    void splitReservationCanceledFirst() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        String paymentKey = paymentKeyOf(original);
        long paymentId = payments.paymentIdOfReservation(original);
        clock.setInstant(AT_18);

        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        assertThat(toss.balance(paymentKey)).isEqualTo(3 * PRICE);
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("SUCCEEDED");
        mockMvc.perform(cancel(alice, original)).andExpect(status().isNoContent());
        assertThat(toss.balance(paymentKey)).isZero();
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("REFUNDED");
        assertThat(toss.cancels().requests()).extracting(CancelRequest::idempotencyKey, CancelRequest::cancelAmount).containsExactly(
                org.assertj.core.groups.Tuple.tuple("cancel-" + paymentId + "-r" + split, PRICE),
                org.assertj.core.groups.Tuple.tuple("cancel-" + paymentId, 3 * PRICE));
    }

    @Test
    @DisplayName("R9: 나뉜 적 없는 예매는 지금처럼 금액 없이 전액 취소한다(통째 선물한 예매 포함). 확인 창의 좌석이 같으면 204다")
    void unsplitReservationIsFullyCanceled() throws Exception {
        long mine = reserve(alice, seat[1], seat[2]);
        long gifted = reserve(alice, seat[3]);
        mockMvc.perform(giftSeats(alice, gifted, "바다", seat[3])).andExpect(status().isNoContent());
        clock.setInstant(AT_18);

        mockMvc.perform(cancelSeats(alice, mine, seat[1], seat[2])).andExpect(status().isNoContent());
        mockMvc.perform(cancelSeats(bada, gifted, seat[3])).andExpect(status().isNoContent());

        assertThat(toss.cancels().requests()).extracting(CancelRequest::cancelAmount).containsExactly(null, null);
        assertThat(toss.cancels().requests()).extracting(CancelRequest::idempotencyKey)
                .containsExactly("cancel-" + payments.paymentIdOfReservation(mine), "cancel-" + payments.paymentIdOfReservation(gifted));
        assertThat(payments.paymentStatusOfReservation(mine)).isEqualTo("REFUNDED");
        assertThat(payments.paymentStatusOfReservation(gifted)).isEqualTo("REFUNDED");
    }

    @Test
    @DisplayName("R9: 확인 창의 좌석이 지금 좌석과 다르면(다른 창에서 먼저 나눠 선물함) 409 RESERVATION_CHANGED이고 토스를 부르지 않는다. 마감 뒤에도 좌석 바뀜이 먼저이고, 시작했으면 시작이 먼저다")
    void cancelWithStaleSeatsIsChanged() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        clock.setInstant(AT_18);

        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2], seat[3], seat[4])), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1])), 409, "RESERVATION_CHANGED");
        clock.setInstant(DEADLINE);
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2], seat[3], seat[4])), 409, "RESERVATION_CHANGED");
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2])), 409, "CANCEL_DEADLINE_PASSED");
        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2], seat[3], seat[4])), 409, "PERFORMANCE_STARTED");

        assertThat(toss.cancels().callCount()).isZero();
        assertThat(payments.reservationStatus(original)).isEqualTo("CONFIRMED");
    }

    @Test
    @DisplayName("R9: 이미 취소한 예매에 같은 좌석으로 다시 보내면 204(환불 없음), 다른 좌석이면 시작 전에는 409 RESERVATION_CHANGED, 시작 뒤에는 409 PERFORMANCE_STARTED다")
    void canceledReservationWithOtherSeats() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        clock.setInstant(AT_18);
        mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2])).andExpect(status().isNoContent());
        toss.clearCalls();

        mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2])).andExpect(status().isNoContent());
        mockMvc.perform(cancel(alice, original)).andExpect(status().isNoContent());
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2], seat[3], seat[4])), 409, "RESERVATION_CHANGED");
        clock.setInstant(DEADLINE);
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2], seat[3], seat[4])), 409, "RESERVATION_CHANGED");
        clock.setInstant(STARTS_AT);
        mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2])).andExpect(status().isNoContent());
        expectProblem(mockMvc.perform(cancelSeats(alice, original, seat[1], seat[2], seat[3], seat[4])), 409, "PERFORMANCE_STARTED");
        assertThat(toss.cancels().callCount()).isZero();
    }

    @Test
    @DisplayName("R9: 나눠 선물로 생긴 예매의 취소를 토스가 거절하면 402이고 그 예매의 거절 횟수만 오르며(결제의 횟수는 그대로), 다음 취소는 cancel-{결제 id}-r{예매 id}-2로 보낸다. "
            + "원래 예매의 거절은 결제의 횟수를 올린다")
    void declinedSplitCancelUsesReservationKey() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        long paymentId = payments.paymentIdOfReservation(original);
        clock.setInstant(AT_18);

        toss.cancels().declineNext();
        expectProblem(mockMvc.perform(cancel(bada, split)), 402, "REFUND_FAILED");
        assertThat(payments.reservationSplit(split).get("cancel_declines")).isEqualTo(1);
        assertThat(payments.paymentCancelState(paymentId).get("cancel_declines")).isEqualTo(0);
        assertThat(payments.reservationStatus(split)).isEqualTo("CONFIRMED");
        assertThat(holds.seatStatus(seat[3])).isEqualTo("SOLD");

        toss.cancels().declineNext();
        expectProblem(mockMvc.perform(cancel(alice, original)), 402, "REFUND_FAILED");
        assertThat(payments.paymentCancelState(paymentId).get("cancel_declines")).isEqualTo(1);
        assertThat(payments.reservationSplit(split).get("cancel_declines")).isEqualTo(1);

        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        mockMvc.perform(cancel(alice, original)).andExpect(status().isNoContent());
        assertThat(toss.cancels().requests()).extracting(CancelRequest::idempotencyKey).containsExactly(
                "cancel-" + paymentId + "-r" + split, "cancel-" + paymentId,
                "cancel-" + paymentId + "-r" + split + "-2", "cancel-" + paymentId + "-2");
        assertThat(toss.balance(paymentKeyOf(original))).isZero();
        assertThat(payments.paymentStatusOfReservation(original)).isEqualTo("REFUNDED");
    }

    @Test
    @DisplayName("R9: 나뉜 예매의 취소 결과를 모르면(502) 예매는 그대로이고, 다시 취소하면 같은 토스 멱등 키로 보내 토스에서 두 번 빠지지 않는다(토스에서 처리됨이어도)")
    void unknownSplitCancelIsRetriedWithSameKey() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        String paymentKey = paymentKeyOf(original);
        clock.setInstant(AT_18);

        toss.cancels().unknownNext(true);
        expectProblem(mockMvc.perform(cancel(bada, split)), 502, "PAYMENT_GATEWAY_ERROR");
        assertThat(payments.reservationStatus(split)).isEqualTo("CONFIRMED");
        assertThat(payments.reservationSplit(split).get("cancel_declines")).isEqualTo(0);
        assertThat(toss.balance(paymentKey)).as("토스에서는 처리됨").isEqualTo(2 * PRICE);

        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        assertThat(toss.balance(paymentKey)).as("같은 키라 다시 빼지 않는다").isEqualTo(2 * PRICE);
        mockMvc.perform(cancel(alice, original)).andExpect(status().isNoContent());
        assertThat(toss.balance(paymentKey)).isZero();
        assertThat(toss.cancels().processedCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("R9·R10: 예전 결제(모의 결제)의 예매도 나눠 선물할 수 있고, 나뉜 예매를 취소하면 토스 없이 환불을 승인한다. 마지막 예매의 취소가 결제를 REFUNDED로 바꾼다")
    void legacyPaymentSplitAndCancelWithoutToss() throws Exception {
        long legacy = legacyReservation(alice, seat[1], seat[2], seat[3]);
        mockMvc.perform(detail(alice, legacy)).andExpect(jsonPath("$.splittable").value(true));
        mockMvc.perform(giftSeats(alice, legacy, "바다", seat[3])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        long paymentId = payments.paymentIdOfReservation(legacy);
        assertThat(payments.reservationSplit(legacy).get("payment_id")).as("나누면서 결제를 잇는다").isEqualTo(paymentId);
        assertThat(payments.reservationSplit(split).get("payment_id")).isEqualTo(paymentId);
        clock.setInstant(AT_18);

        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        assertThat(payments.paymentStatusOfReservation(legacy)).isEqualTo("SUCCEEDED");
        mockMvc.perform(cancel(alice, legacy)).andExpect(status().isNoContent());
        assertThat(payments.paymentStatusOfReservation(legacy)).isEqualTo("REFUNDED");
        assertThat(toss.cancels().callCount()).isZero();
    }

    @Test
    @DisplayName("되돌리기 호환: 직전 판 백엔드가 만든 예매(결제 열이 비어 있음)도 결제의 reservation_id로 결제를 찾아 취소(전액)·나눠 선물·나뉜 예매 취소를 한다")
    void reservationWithoutPaymentIdFromPreviousBackend() throws Exception {
        long whole = reserve(alice, seat[1]);
        payments.clearReservationPayment(whole);
        long toSplit = reserve(alice, seat[2], seat[3]);
        payments.clearReservationPayment(toSplit);
        long splitPayment = payments.paymentIdOfReservation(toSplit);
        clock.setInstant(AT_18);

        mockMvc.perform(cancel(alice, whole)).andExpect(status().isNoContent());
        assertThat(payments.paymentStatusOfReservation(whole)).isEqualTo("REFUNDED");
        assertThat(payments.reservationSplit(whole).get("payment_id")).as("취소하며 결제를 이었다")
                .isEqualTo(payments.paymentIdOfReservation(whole));
        assertThat(toss.cancels().requests()).extracting(CancelRequest::idempotencyKey, CancelRequest::cancelAmount)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("cancel-" + payments.paymentIdOfReservation(whole), null));

        mockMvc.perform(giftSeats(alice, toSplit, "바다", seat[3])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        assertThat(payments.reservationSplit(toSplit).get("payment_id")).isEqualTo(splitPayment);
        mockMvc.perform(cancel(alice, toSplit)).andExpect(status().isNoContent());
        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        assertThat(payments.paymentStatusOfReservation(split)).isEqualTo("REFUNDED");
        assertThat(toss.balance(paymentKeyOf(split))).isZero();
    }

    @Test
    @DisplayName("되돌리기 호환: 직전 판 백엔드가 나뉜 원래 예매를 취소해 결제를 전액 취소하고 REFUNDED로 바꿨어도, 받는 사람은 나뉜 예매를 취소할 수 있다(토스는 이미 취소된 결제, 결제는 REFUNDED 그대로)")
    void splitCancelAfterPreviousBackendRefundedPayment() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);
        // 직전 판 백엔드의 원래 예매 취소: 금액 없이 전액 취소하고, 원래 예매 CANCELED·그 좌석 AVAILABLE·결제 REFUNDED.
        String paymentKey = paymentKeyOf(original);
        toss.cancel(new CancelRequest(paymentKey, "예매 취소", "cancel-" + payments.paymentIdOfReservation(original)));
        payments.updateReservationStatus(original, "CANCELED", clock.instant());
        holds.updateSeat(seat[1], "AVAILABLE", null);
        holds.updateSeat(seat[2], "AVAILABLE", null);
        payments.updatePaymentStatus((String) payments.paymentRowOfReservation(original).get("order_id"), "REFUNDED");
        toss.clearCalls();
        clock.setInstant(AT_18);

        mockMvc.perform(cancel(bada, split)).andExpect(status().isNoContent());
        assertThat(toss.cancelOutcomes()).extracting(CancelOutcome::code).containsExactly("ALREADY_CANCELED_PAYMENT");
        assertThat(payments.reservationStatus(split)).isEqualTo("CANCELED");
        assertThat(holds.seatStatus(seat[3])).isEqualTo("AVAILABLE");
        assertThat(holds.seatStatus(seat[4])).isEqualTo("AVAILABLE");
        assertThat(payments.paymentStatusOfReservation(split)).isEqualTo("REFUNDED");
    }

    @Test
    @DisplayName("R9: 선물받은 예매(나눠 선물로 생긴 예매)는 받는 사람이 같은 마감으로 취소한다. 마감이 지난 18:50에 받은 예매는 409 CANCEL_DEADLINE_PASSED다")
    void splitReservationReceivedAfterDeadline() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        clock.setInstant(STARTS_AT.minus(Duration.ofMinutes(10)));
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);

        expectProblem(mockMvc.perform(cancel(bada, split)), 409, "CANCEL_DEADLINE_PASSED");
        assertThat(toss.cancels().callCount()).isZero();
    }

    @Test
    @DisplayName("가짜 토스가 모르는 결제(다시 시작하기 전에 승인한 결제 흉내)의 취소는 통합 테스트(엄격 모드)에서 500으로 끝나 판정 없이 통과하지 않는다. 예매는 그대로다")
    void unknownPaymentInStrictModeIsServerError() throws Exception {
        long reservation = reserve(alice, seat[1]);
        toss.reset();
        clock.setInstant(AT_18);

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 500, "INTERNAL_ERROR");
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("SUCCEEDED");
    }

    @Test
    @DisplayName("결제를 찾을 수 없는 예매(예매의 결제 열이 비었고 그 예매를 가리키는 결제도 없음)의 취소는 예매가 없다는 404가 아니라 예상하지 못한 오류(500)다. 없는 예매는 404 그대로다")
    void reservationWithoutAnyPaymentIsServerError() throws Exception {
        Instant at = clock.instant();
        long hold = holds.insertHold(alice, performance, "PAID", at, at.plusSeconds(300));
        long orphan = payments.insertReservation(alice, performance, hold, PRICE, at);
        payments.insertReservationSeat(orphan, seat[1]);
        holds.updateSeat(seat[1], "SOLD", null);
        clock.setInstant(AT_18);

        expectProblem(mockMvc.perform(cancel(alice, orphan)), 500, "INTERNAL_ERROR");
        assertThat(payments.reservationStatus(orphan)).isEqualTo("CONFIRMED");
        expectProblem(mockMvc.perform(cancel(alice, orphan + 1000)), 404, "NOT_FOUND");
        assertThat(toss.cancels().callCount()).isZero();
    }

    // ---- 도우미 ----

    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = createHold(userId, seatIds);
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    /** 승인 응답의 일부 취소 가능 여부를 정해 결제한다(null이면 응답에 없음). */
    private long reserveWithPartialCancelable(long userId, Boolean partialCancelable, long... seatIds) throws Exception {
        long holdId = createHold(userId, seatIds);
        Order order = prepareOrder(userId, holdId);
        toss.setPartialCancelable(order.orderId(), partialCancelable);
        return reservationId(mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated()).andReturn());
    }

    private long createHold(long userId, long... seatIds) throws Exception {
        return holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
    }

    /** SQL로 넣은 예전 결제(모의 결제, 결제 키 없음)의 예매. 예매의 결제 열은 비어 있다(V14 이전처럼). */
    private long legacyReservation(long userId, long... seatIds) {
        Instant at = clock.instant();
        long hold = holds.insertHold(userId, performance, "PAID", at, at.plusSeconds(300));
        long reservation = payments.insertReservation(userId, performance, hold, PRICE * seatIds.length, at);
        for (long seatId : seatIds) {
            payments.insertReservationSeat(reservation, seatId);
            holds.updateSeat(seatId, "SOLD", null);
        }
        payments.insertPayment(userId, hold, PRICE * seatIds.length, "SUCCEEDED", reservation, at);
        return reservation;
    }

    private long onlyReservationOf(long userId) throws Exception {
        String body = mockMvc.perform(reservations(userId)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = com.jayway.jsonpath.JsonPath.read(body, "$[*].id");
        assertThat(ids).hasSize(1);
        return ids.get(0).longValue();
    }

    private String paymentKeyOf(long reservation) {
        return (String) Objects.requireNonNull(payments.paymentRowOfReservation(reservation).get("payment_key"));
    }

    private long holdOf(long reservation) {
        return (long) payments.reservation(reservation).get("hold_id");
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
