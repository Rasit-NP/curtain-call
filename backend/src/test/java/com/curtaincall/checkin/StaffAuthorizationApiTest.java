package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.CheckInRequests.withBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.CheckInRequests;
import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.QueueRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestRedis;
import com.curtaincall.support.TestStaff;

/**
 * 직원 권한(Issue #175, R6·R15, spec 3.4, 6.4, 6.7, 6.17, 6.18, 결정 0702의 6번·0710). 입장 처리는 직원만, 줄 서기·선점·결제는 직원이 아닌 회원만 한다.
 * 순서는 401 AUTH_REQUIRED → 403 FORBIDDEN → 400·404·409다. 직원의 줄 서기·선점·결제가 대기열(Redis)·토스를 부르지 않는 것은 Redis를 멈추고(부르면 503) 토스 호출 수로 본다.
 */
class StaffAuthorizationApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-01 21:00(시계 기본값 19:00과 같은 날). */
    private static final Instant STARTS_AT = Instant.parse("2026-12-01T12:00:00Z");
    private static final String FORBIDDEN_DETAIL = "이 계정으로는 이용할 수 없는 기능입니다.";

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private TestStaff staff;

    private long member;
    private long usher;
    private long performance;
    private long startedPerformance;
    private long seat;
    private boolean paused;

    @BeforeEach
    void createData() {
        member = testUsers.create("member", "member-password", "회원님");
        usher = staff.createAllVenues("usher", "안내원");
        long venue = performances.createVenue("권한홀");
        performance = performances.createPerformance("권한 공연", venue, STARTS_AT, 30000);
        seat = performances.addSeat(performance, "A", 1, 1, 1);
        startedPerformance = performances.createPerformance("시작한 공연", venue, STARTS_AT.minus(Duration.ofHours(2)), 30000);
        performances.addSeat(startedPerformance, "A", 1, 1, 1);
    }

    @AfterEach
    void unpauseRedis() {
        if (paused) {
            TestRedis.unpause(REDIS);
            paused = false;
        }
    }

    @Test
    @DisplayName("R6: 로그인하지 않은 회차 목록·입장 처리는 401 AUTH_REQUIRED이고 입장을 기록하지 않는다(본문이 잘못돼도 401)")
    void anonymousIsUnauthorized() throws Exception {
        long reservation = reserve(member);
        String code = staff.entryCode(reservation);

        expectProblem(mockMvc.perform(get("/api/staff/performances")), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(CheckInRequests.anonymous(performance, "{\"entryCode\":\"" + code + "\"}")), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(CheckInRequests.anonymous(performance, "not json")), 401, "AUTH_REQUIRED");
        expectProblem(mockMvc.perform(CheckInRequests.anonymous(999_999L, "{}")), 401, "AUTH_REQUIRED");
        assertThat(staff.countCheckedIn()).isZero();
    }

    @Test
    @DisplayName("R6: 직원이 아닌 회원의 회차 목록·입장 처리는 403 FORBIDDEN이고(본문이 잘못되거나 없는 회차여도 403) 입장을 기록하지 않는다")
    void memberIsForbidden() throws Exception {
        long reservation = reserve(member);
        String code = staff.entryCode(reservation);

        expectForbidden(mockMvc.perform(CheckInRequests.performances(member)));
        expectForbidden(mockMvc.perform(byEntryCode(member, performance, code)));
        expectForbidden(mockMvc.perform(withBody(member, performance, "not json")));
        expectForbidden(mockMvc.perform(withBody(member, 999_999L, "{}")));
        assertThat(staff.countCheckedIn()).isZero();
    }

    @Test
    @DisplayName("R6: 직원 계정의 줄 서기·순서 확인·나가기는 403 FORBIDDEN이고 대기열(Redis)을 부르지 않는다(Redis가 멈춰도 503이 아님, 시작한 공연·없는 공연도 403)")
    void staffCannotQueue() throws Exception {
        pauseRedis();
        for (long target : new long[] {performance, startedPerformance, 999_999L}) {
            expectForbidden(mockMvc.perform(QueueRequests.enter(usher, target)));
            expectForbidden(mockMvc.perform(QueueRequests.check(usher, target)));
            expectForbidden(mockMvc.perform(QueueRequests.leave(usher, target)));
        }
        TestRedis.unpause(REDIS);
        paused = false;
        assertThat(testQueues.countKeys()).isZero();
    }

    @Test
    @DisplayName("R6: 직원 계정의 선점은 403 FORBIDDEN이고 입장 확인(Redis)을 하지 않으며 선점이 생기지 않는다(시작한 공연·없는 공연·잘못된 본문도 403)")
    void staffCannotHold() throws Exception {
        pauseRedis();
        expectForbidden(mockMvc.perform(HoldRequests.holdWithoutAdmission(usher, performance, seat)));
        expectForbidden(mockMvc.perform(HoldRequests.holdWithoutAdmission(usher, startedPerformance, seat)));
        expectForbidden(mockMvc.perform(HoldRequests.holdWithoutAdmission(usher, 999_999L, seat)));
        expectForbidden(mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/holds")
                .with(com.curtaincall.support.AuthRequests.asUser(usher))
                .contentType(org.springframework.http.MediaType.APPLICATION_JSON).content("not json")));
        assertThat(holds.countHolds()).isZero();
        assertThat(holds.seatStatus(seat)).isEqualTo("AVAILABLE");
    }

    @Test
    @DisplayName("R6: 직원 계정의 결제 준비·결제 승인은 403 FORBIDDEN이고 토스를 부르지 않으며 주문이 생기지 않는다(남의 선점, 없는 선점, 남의 주문도 403)")
    void staffCannotPay() throws Exception {
        long holdId = HoldRequests.holdId(mockMvc.perform(HoldRequests.hold(member, performance, seat)).andExpect(status().isCreated()).andReturn());
        PaymentRequests.Order order = prepareOrder(member, holdId);
        int paymentsBefore = payments.countPayments();
        toss.clearCalls();

        expectForbidden(mockMvc.perform(PaymentRequests.prepare(usher, holdId)));
        expectForbidden(mockMvc.perform(PaymentRequests.prepare(usher, 999_999L)));
        expectForbidden(mockMvc.perform(PaymentRequests.prepareWithBody(usher, "not json")));
        expectForbidden(mockMvc.perform(PaymentRequests.confirm(usher, order.orderId(), PaymentRequests.paymentKey(order.orderId()), order.amount())));
        expectForbidden(mockMvc.perform(PaymentRequests.confirmWithBody(usher, "{}")));

        assertThat(payments.countPayments()).isEqualTo(paymentsBefore);
        assertThat(payments.orderStatus(order.orderId())).isEqualTo("READY");
        assertThat(toss.confirms().callCount() + toss.cancels().callCount() + toss.lookups().callCount()).isZero();
    }

    @Test
    @DisplayName("R6: 직원 행을 지우면 이미 받은 토큰의 다음 입장 처리부터 403이고, 직원 행을 더하면 다시 로그인하지 않아도 입장 처리가 된다(역할을 요청마다 DB에서 읽음)")
    void staffRoleIsReadPerRequest() throws Exception {
        long first = reserve(member);
        mockMvc.perform(CheckInRequests.performances(usher)).andExpect(status().isOk());

        staff.removeStaff(usher);
        expectForbidden(mockMvc.perform(byEntryCode(usher, performance, staff.entryCode(first))));
        assertThat(staff.countCheckedIn()).isZero();
        // 직원이 아니게 된 계정은 회원처럼 줄을 설 수 있다.
        mockMvc.perform(QueueRequests.enter(usher, performance)).andExpect(status().isOk());

        staff.makeStaff(member, true);
        mockMvc.perform(byEntryCode(member, performance, staff.entryCode(first))).andExpect(status().isOk());
        expectForbidden(mockMvc.perform(QueueRequests.enter(member, performance)));
    }

    private void pauseRedis() {
        TestRedis.pause(REDIS);
        paused = true;
    }

    private long reserve(long userId) throws Exception {
        long holdId = HoldRequests.holdId(mockMvc.perform(HoldRequests.hold(userId, performance, seat)).andExpect(status().isCreated()).andReturn());
        return PaymentRequests.reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    private static void expectForbidden(ResultActions result) throws Exception {
        expectProblem(result, 403, "FORBIDDEN")
                .andExpect(jsonPath("$.status").value(403))
                .andExpect(jsonPath("$.detail").value(FORBIDDEN_DETAIL));
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }
}
