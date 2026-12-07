package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.cancelSeats;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestStaff;

/**
 * 입장한 예매의 취소·선물 거절과 그 오류 순서(Issue #175, R9·R10·R7·R15, spec 6.13의 5-1번, 6.15의 6-1번, 결정 0703의 7번), 직원 계정에 하는 선물(R10, 결정 0701의 1번).
 *
 * <p>공연은 한국 2026-12-20 19:00이다. 결제는 시계 기본값(12월 1일)에 하고, 입장 처리는 그날 17:00(취소 마감 18:40 전)에 한다.
 */
class CheckedInReservationApiTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** 한국 시간 2026-12-20 17:00. 입장 가능 시간이고 취소 마감 전이다. */
    private static final Instant AT_17 = STARTS_AT.minus(Duration.ofHours(2));

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private TestStaff staff;

    private long alice;
    private long bada;
    private long carol;
    private long usher;
    private long performance;
    private final long[] seat = new long[9];

    @BeforeEach
    void createData() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        carol = testUsers.create("carol", "carol-password", "캐롤");
        usher = staff.createAllVenues("usher", "Usher");
        long venue = performances.createVenue("입장예매홀");
        performance = performances.createPerformance("입장 예매 공연", venue, STARTS_AT, 30000);
        for (int n = 1; n <= 8; n++) {
            seat[n] = performances.addSeat(performance, "A", n, 1, n);
        }
    }

    // ---- 취소(R9) ----

    @Test
    @DisplayName("R9: 입장한 예매를 취소하면 409 RESERVATION_CHECKED_IN이고 토스를 부르지 않으며 예매·좌석·결제는 그대로다(취소 마감 전)")
    void cancelCheckedInReservation() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        checkIn(reservation);
        Map<String, Object> before = payments.reservation(reservation);
        Map<String, Object> paymentBefore = payments.paymentRowOfReservation(reservation);
        toss.clearCalls();

        expectProblem(mockMvc.perform(cancel(alice, reservation)), 409, "RESERVATION_CHECKED_IN")
                .andExpect(jsonPath("$.detail").value("입장한 예매는 취소하거나 선물할 수 없습니다."));
        expectProblem(mockMvc.perform(cancelSeats(alice, reservation, seat[1], seat[2])), 409, "RESERVATION_CHECKED_IN");

        assertThat(toss.cancels().callCount()).isZero();
        assertThat(payments.reservation(reservation)).isEqualTo(before);
        assertThat(payments.paymentRowOfReservation(reservation)).isEqualTo(paymentBefore);
        assertThat(holds.seatStatus(seat[1])).isEqualTo("SOLD");
        assertThat(holds.seatStatus(seat[2])).isEqualTo("SOLD");
    }

    @Test
    @DisplayName("R9: 입장한 예매는 좌석 목록이 다름(RESERVATION_CHANGED)·취소 마감(CANCEL_DEADLINE_PASSED)보다 먼저 RESERVATION_CHECKED_IN이다")
    void cancelOrderCheckedInBeforeChangedAndDeadline() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        checkIn(reservation);

        expectProblem(mockMvc.perform(cancelSeats(alice, reservation, seat[1])), 409, "RESERVATION_CHECKED_IN");
        clock.setInstant(STARTS_AT.minus(Duration.ofMinutes(10)));
        expectProblem(mockMvc.perform(cancel(alice, reservation)), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(cancelSeats(alice, reservation, seat[3])), 409, "RESERVATION_CHECKED_IN");
    }

    @Test
    @DisplayName("R7·R9: 시작한 공연의 입장한 예매를 취소하면 409 PERFORMANCE_STARTED다(공연 시작이 입장한 예매보다 먼저). 이미 취소한 예매는 지금처럼 204다")
    void cancelOrderStartedFirst() throws Exception {
        long reservation = reserve(alice, seat[1]);
        long canceled = reserve(bada, seat[2]);
        mockMvc.perform(cancel(bada, canceled)).andExpect(status().isNoContent());
        checkIn(reservation);

        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(cancel(alice, reservation)), 409, "PERFORMANCE_STARTED");
        clock.setInstant(AT_17);
        mockMvc.perform(cancel(bada, canceled)).andExpect(status().isNoContent());
    }

    // ---- 선물(R10) ----

    @Test
    @DisplayName("R10: 입장한 예매를 통째 선물·나눠 선물하면 409 RESERVATION_CHECKED_IN이고 예매·입장 코드는 그대로다")
    void giftCheckedInReservation() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        String code = checkIn(reservation);
        Map<String, Object> before = payments.reservation(reservation);

        expectProblem(mockMvc.perform(gift(alice, reservation, "바다")), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(giftSeats(alice, reservation, "바다", seat[1], seat[2])), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(giftSeats(alice, reservation, "바다", seat[2])), 409, "RESERVATION_CHECKED_IN");

        assertThat(payments.reservation(reservation)).isEqualTo(before);
        assertThat(payments.countReservations()).isEqualTo(1);
        assertThat(staff.entryCode(reservation)).isEqualTo(code);
        assertThat(staff.retiredEntryCodes()).isEmpty();
    }

    @Test
    @DisplayName("R10: 입장한 예매는 좌석 목록이 다름·나눠 선물할 수 없는 결제·없는 받는 사람·나에게 선물·받는 사람 4석 초과보다 먼저 RESERVATION_CHECKED_IN이다")
    void giftOrderCheckedInBeforeOthers() throws Exception {
        long reservation = reserveWithPartialCancelable(alice, false, seat[1], seat[2]);
        reserve(carol, seat[5], seat[6], seat[7], seat[8]);
        checkIn(reservation);

        expectProblem(mockMvc.perform(giftSeats(alice, reservation, "바다", seat[3])), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(giftSeats(alice, reservation, "바다", seat[1])), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(gift(alice, reservation, "없는사람")), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(gift(alice, reservation, "Alice")), 409, "RESERVATION_CHECKED_IN");
        expectProblem(mockMvc.perform(gift(alice, reservation, "캐롤")), 409, "RESERVATION_CHECKED_IN");
    }

    @Test
    @DisplayName("R7·R10: 시작한 공연의 입장한 예매를 선물하면 409 PERFORMANCE_STARTED, 선물받아 입장한 예매를 다시 선물하면 409 REGIFT_NOT_ALLOWED, "
            + "이미 선물한 같은 요청은 받는 사람이 입장했어도 204다")
    void giftOrderStartedRegiftAlreadyGiftedFirst() throws Exception {
        long mine = reserve(alice, seat[1]);
        long gifted = reserve(alice, seat[2]);
        mockMvc.perform(gift(alice, gifted, "바다")).andExpect(status().isNoContent());
        checkIn(mine);
        checkIn(gifted);

        mockMvc.perform(gift(alice, gifted, "바다")).andExpect(status().isNoContent());
        expectProblem(mockMvc.perform(gift(bada, gifted, "캐롤")), 409, "REGIFT_NOT_ALLOWED");
        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(gift(alice, mine, "캐롤")), 409, "PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("R10: 받는 분 닉네임이 직원 계정이면 없는 회원과 같이 404 RECIPIENT_NOT_FOUND이고(대소문자·NFC가 달라도) 예매는 그대로다. 시연용 직원의 닉네임('입장 직원')은 400 INVALID_INPUT이다")
    void giftToStaffIsRecipientNotFound() throws Exception {
        long reservation = reserve(alice, seat[1]);
        staff.createAllVenues("hangul.usher", "한글직원");
        Map<String, Object> before = payments.reservation(reservation);

        for (String nickname : new String[] {"Usher", "usher", "USHER", "한글직원", Normalizer.normalize("한글직원", Normalizer.Form.NFD)}) {
            expectProblem(mockMvc.perform(gift(alice, reservation, nickname)), 404, "RECIPIENT_NOT_FOUND");
            expectProblem(mockMvc.perform(giftSeats(alice, reservation, nickname, seat[1])), 404, "RECIPIENT_NOT_FOUND");
        }
        expectProblem(mockMvc.perform(gift(alice, reservation, "입장 직원")), 400, "INVALID_INPUT");

        assertThat(payments.reservation(reservation)).isEqualTo(before);
        assertThat(staff.retiredEntryCodes()).isEmpty();
        // 직원이 아니게 되면 그 닉네임으로 선물할 수 있다(직원인지는 요청마다 읽는다).
        staff.removeStaff(usher);
        mockMvc.perform(gift(alice, reservation, "Usher")).andExpect(status().isNoContent());
        assertThat(payments.reservationOwner(reservation)).isEqualTo(usher);
    }

    /** AT_17로 시계를 옮겨 직원이 예매를 입장 처리한다(200이어야 한다). 입장 처리한 입장 코드를 돌려준다. */
    private String checkIn(long reservation) throws Exception {
        clock.setInstant(AT_17);
        String code = staff.entryCode(reservation);
        mockMvc.perform(byEntryCode(usher, performance, code)).andExpect(status().isOk());
        return code;
    }

    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    private long reserveWithPartialCancelable(long userId, Boolean partialCancelable, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
        Order order = prepareOrder(userId, holdId);
        toss.setPartialCancelable(order.orderId(), partialCancelable);
        return reservationId(mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isCreated()).andReturn());
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
