package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.CheckInRequests.byReservationNumber;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.curtaincall.support.CheckInRequests;
import com.curtaincall.support.QueueRequests;
import com.curtaincall.support.SeatEventIntegrationTest;
import com.curtaincall.support.SseClient;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestRedis;
import com.curtaincall.support.TestStaff;

/**
 * 입장 처리는 좌석 상태와 좌석 알림(R11), 대기열과 그 입장(R12·R13)을 바꾸지 않는다(Issue #175, R15, spec 2.3·2.7).
 * 좌석 알림이 '오지 않음'은 뒤에 일으킨 변경(표지)의 알림에 그 좌석이 없는지로 본다(결정 0443). 대기열을 부르지 않음은 Redis를 멈춰도 입장 처리가 되는지로 본다.
 *
 * <p>공연은 한국 2026-12-01 21:00, 입장 인원 1명이다. 시계 기본값(그날 19:00)이 입장 가능 시간이다.
 */
class CheckInSideEffectsTest extends SeatEventIntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-01T12:00:00Z");

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private TestStaff staff;

    private long alice;
    private long bob;
    private long carol;
    private long usher;
    private long performance;
    private long a1;
    private long a2;
    private long a5;
    private boolean paused;

    @BeforeEach
    void setUp() {
        alice = testUsers.create("alice", "alice-password", "앨리스");
        bob = testUsers.create("bob", "bob-password", "밥밥");
        carol = testUsers.create("carol", "carol-password", "캐롤");
        usher = staff.createAllVenues("usher", "안내원");
        long venue = performances.createVenue("부작용홀");
        long work = performances.createWork("입장 인원 하나", null, 1);
        performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a5 = performances.addSeat(performance, "A", 5, 2, 1);
    }

    @AfterEach
    void unpauseRedis() {
        if (paused) {
            TestRedis.unpause(REDIS);
            paused = false;
        }
    }

    @Test
    @DisplayName("R11: 입장 처리(성공·거절)는 좌석 알림을 보내지 않는다(연결한 사용자에게 그 좌석의 알림이 가지 않고 좌석은 SOLD 그대로)")
    void checkInIsNotNotified() throws Exception {
        long reservation = reserve(alice, a1, a2);
        SseClient client = subscribe(performance);
        advance(ONE_SECOND);

        mockMvc.perform(byEntryCode(usher, performance, staff.entryCode(reservation))).andExpect(status().isOk());
        mockMvc.perform(byEntryCode(usher, performance, staff.entryCode(reservation))).andExpect(status().isConflict());
        mockMvc.perform(hold(carol, performance, a5)).andExpect(status().isCreated());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a5, "HELD"));
        assertThat(holds.seatStatus(a1)).isEqualTo("SOLD");
        assertThat(holds.seatStatus(a2)).isEqualTo("SOLD");
    }

    @Test
    @DisplayName("R12: 입장 처리는 대기열과 그 입장을 바꾸지 않는다(입장해 있는 사용자는 ADMITTED, 기다리는 사람의 ahead가 그대로)")
    void checkInDoesNotTouchQueue() throws Exception {
        long reservation = reserve(alice, a1);
        mockMvc.perform(QueueRequests.enter(bob, performance)).andExpect(jsonPath("$.status").value("ADMITTED"));
        mockMvc.perform(QueueRequests.enter(carol, performance)).andExpect(jsonPath("$.status").value("WAITING"));
        Set<String> admitted = testQueues.admitted(performance);
        Set<String> waiting = testQueues.waiting(performance);

        mockMvc.perform(byEntryCode(usher, performance, staff.entryCode(reservation))).andExpect(status().isOk());
        mockMvc.perform(CheckInRequests.performances(usher)).andExpect(status().isOk());

        assertThat(testQueues.admitted(performance)).isEqualTo(admitted).containsExactly(Long.toString(bob));
        assertThat(testQueues.waiting(performance)).isEqualTo(waiting).containsExactly(Long.toString(carol));
        mockMvc.perform(QueueRequests.check(bob, performance)).andExpect(jsonPath("$.status").value("ADMITTED"));
        mockMvc.perform(QueueRequests.check(carol, performance))
                .andExpect(jsonPath("$.status").value("WAITING"))
                .andExpect(jsonPath("$.ahead").value(0));
    }

    @Test
    @DisplayName("R13: 입장 처리와 회차 목록은 대기열의 입장을 확인하지 않아 Redis가 응답하지 않아도 된다(Redis 컨테이너를 멈춤)")
    void checkInWorksWithoutRedis() throws Exception {
        long first = reserve(alice, a1);
        long second = reserve(bob, a2);
        TestRedis.pause(REDIS);
        paused = true;

        mockMvc.perform(CheckInRequests.performances(usher)).andExpect(status().isOk()).andExpect(jsonPath("$[0].id").value(performance));
        mockMvc.perform(byEntryCode(usher, performance, staff.entryCode(first))).andExpect(status().isOk());
        mockMvc.perform(byReservationNumber(usher, performance, payments.reservationNumber(second))).andExpect(status().isOk());
        assertThat(staff.countCheckedIn()).isEqualTo(2);
    }

    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }
}
