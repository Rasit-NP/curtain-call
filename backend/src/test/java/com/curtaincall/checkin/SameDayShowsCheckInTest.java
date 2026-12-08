package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.CheckInRequests.byReservationNumber;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.detail;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.performance.application.PerformanceGenerator;
import com.curtaincall.support.CheckInRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestStaff;
import com.jayway.jsonpath.JsonPath;

/**
 * 같은 공연장·같은 날 두 회차(Issue #186: 매일 23:55 회차를 더해 평일 19:30·23:55). 공연 주기 생성이 실제로 만든 두 회차로 직원의 입장 처리할 회차 목록과
 * '다른 회차의 표' 거절, 23:55 회차의 취소 마감·시작·입장 처리 마감 경계를 본다. 규칙(R7·R9·R15)은 바꾸지 않았고 23:55 회차에 그대로 적용되는지만 본다.
 *
 * <p>시각: 2026-11-30(월) 한국 12:00에 생성기를 돌려 12-01(화)의 19:30(10:30Z)·23:55(14:55Z) 회차를 얻는다. 그날의 입장 가능 시간은 2026-12-01T15:00:00Z(다음 날 0시) 전까지다.
 * 값은 구현의 상수를 쓰지 않고 한국 시간을 UTC로 옮겨 적는다.
 */
class SameDayShowsCheckInTest extends IntegrationTest {

    /** 한국 2026-11-30(월) 12:00. 내일(12-01, 화)부터 만든다. */
    private static final Instant GENERATED_AT = Instant.parse("2026-11-30T03:00:00Z");
    /** 한국 2026-12-01(화) 19:30. */
    private static final Instant EVENING = Instant.parse("2026-12-01T10:30:00Z");
    /** 한국 2026-12-01(화) 23:55. */
    private static final Instant LATE = Instant.parse("2026-12-01T14:55:00Z");
    /** 한국 2026-12-02 0시. */
    private static final Instant NEXT_DAY_START = Instant.parse("2026-12-01T15:00:00Z");
    /** 23:55 회차의 취소 마감(시작 20분 전, 한국 23:35). */
    private static final Instant LATE_CANCEL_DEADLINE = Instant.parse("2026-12-01T14:35:00Z");
    private static final Duration MS = Duration.ofMillis(1);

    @Autowired
    private PerformanceGenerator generator;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestPayments payments;

    @Autowired
    private TestStaff staff;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long alice;
    private long bada;
    private long usher;
    private long evening;
    private long late;
    private List<Long> eveningSeats;
    private List<Long> lateSeats;

    @BeforeEach
    void generateTwoShows() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        long venue = performances.createVenue("두회차홀");
        for (int number = 1; number <= 4; number++) {
            performances.addVenueSeat(venue, "A", number, 1, number);
        }
        usher = staff.createForVenues("usher", "안내원", venue);
        clock.setInstant(GENERATED_AT);
        generator.generateUpcoming();
        evening = performanceAt(venue, EVENING);
        late = performanceAt(venue, LATE);
        eveningSeats = seatsOf(evening);
        lateSeats = seatsOf(late);
        // 한국 12-01 18:00. 두 회차 모두 시작 전이다.
        clock.setInstant(Instant.parse("2026-12-01T09:00:00Z"));
    }

    @Test
    @DisplayName("R15: 같은 공연장의 그날 두 회차(19:30·23:55)가 입장 처리할 회차 목록에 시작 시각순으로 둘 다 나오고, 19:30 회차가 시작한 뒤에도 둘 다 나오며 자정이 지나면 둘 다 빠진다")
    void bothShowsAreListedUntilMidnight() throws Exception {
        expectListed().andExpect(jsonPath("$[*].id", contains(asInt(evening), asInt(late))))
                .andExpect(jsonPath("$[0].startsAt").value("2026-12-01T10:30:00Z"))
                .andExpect(jsonPath("$[1].startsAt").value("2026-12-01T14:55:00Z"))
                .andExpect(jsonPath("$[0].venue").value("두회차홀"))
                .andExpect(jsonPath("$[1].venue").value("두회차홀"));

        clock.setInstant(EVENING.plus(Duration.ofMinutes(30)));
        expectListed().andExpect(jsonPath("$[*].id", contains(asInt(evening), asInt(late))));

        clock.setInstant(NEXT_DAY_START.minus(MS));
        expectListed().andExpect(jsonPath("$[*].id", contains(asInt(evening), asInt(late))));

        clock.setInstant(NEXT_DAY_START);
        expectListed().andExpect(jsonPath("$[*].id", not(hasItem(asInt(evening)))))
                .andExpect(jsonPath("$[*].id", not(hasItem(asInt(late)))))
                .andExpect(jsonPath("$[*].startsAt", contains("2026-12-02T10:30:00Z", "2026-12-02T14:55:00Z")));
    }

    @Test
    @DisplayName("R15: 19:30 회차를 고르고 같은 공연장·같은 날 23:55 회차의 표를 입장 코드와 예매번호로 보내면 409 WRONG_PERFORMANCE이고 덧붙임 performance가 23:55 회차다. "
            + "반대 방향도 같고 입장 기록은 남지 않는다")
    void otherShowOfSameDayIsWrongPerformance() throws Exception {
        long eveningTicket = reserve(alice, evening, eveningSeats.get(0));
        long lateTicket = reserve(bada, late, lateSeats.get(0));
        clock.setInstant(EVENING.plus(Duration.ofMinutes(30)));

        expectProblem(mockMvc.perform(byEntryCode(usher, evening, entryCodeOf(bada, lateTicket))), 409, "WRONG_PERFORMANCE")
                .andExpect(jsonPath("$.performance.id").value(late))
                .andExpect(jsonPath("$.performance.startsAt").value("2026-12-01T14:55:00Z"))
                .andExpect(jsonPath("$.performance.venue").value("두회차홀"));
        expectProblem(mockMvc.perform(byReservationNumber(usher, evening, payments.reservationNumber(lateTicket))), 409, "WRONG_PERFORMANCE")
                .andExpect(jsonPath("$.performance.id").value(late));

        expectProblem(mockMvc.perform(byEntryCode(usher, late, entryCodeOf(alice, eveningTicket))), 409, "WRONG_PERFORMANCE")
                .andExpect(jsonPath("$.performance.id").value(evening))
                .andExpect(jsonPath("$.performance.startsAt").value("2026-12-01T10:30:00Z"));
        expectProblem(mockMvc.perform(byReservationNumber(usher, late, payments.reservationNumber(eveningTicket))), 409, "WRONG_PERFORMANCE")
                .andExpect(jsonPath("$.performance.id").value(evening));

        assertThat(staff.checkedInAt(eveningTicket)).isNull();
        assertThat(staff.checkedInAt(lateTicket)).isNull();
        assertThat(staff.countCheckedIn()).isZero();
        // 자기 회차를 고르면 입장한다.
        mockMvc.perform(byEntryCode(usher, late, entryCodeOf(bada, lateTicket))).andExpect(status().isOk());
        mockMvc.perform(byEntryCode(usher, evening, entryCodeOf(alice, eveningTicket))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("R9·R7: 23:55 회차는 23:34:59.999까지 취소하고, 23:35부터 CANCEL_DEADLINE_PASSED, 23:55부터 PERFORMANCE_STARTED(선점도)다")
    void lateShowCancelDeadlineAndStart() throws Exception {
        long early = reserve(alice, late, lateSeats.get(0));
        long onDeadline = reserve(bada, late, lateSeats.get(1));

        clock.setInstant(LATE_CANCEL_DEADLINE.minus(MS));
        mockMvc.perform(cancel(alice, early)).andExpect(status().isNoContent());
        clock.setInstant(LATE_CANCEL_DEADLINE);
        expectProblem(mockMvc.perform(cancel(bada, onDeadline)), 409, "CANCEL_DEADLINE_PASSED");
        clock.setInstant(LATE.minus(MS));
        mockMvc.perform(hold(alice, late, lateSeats.get(2))).andExpect(status().isCreated());
        clock.setInstant(LATE);
        expectProblem(mockMvc.perform(cancel(bada, onDeadline)), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(hold(alice, late, lateSeats.get(3))), 409, "PERFORMANCE_STARTED");
    }

    @Test
    @DisplayName("R15: 23:55 회차는 시작 뒤 23:59:59.999까지 입장 처리하고, 자정(다음 날 0시)부터는 CHECK_IN_CLOSED다")
    void lateShowCheckInClosesAtMidnight() throws Exception {
        long inTime = reserve(alice, late, lateSeats.get(0));
        long tooLate = reserve(bada, late, lateSeats.get(1));

        clock.setInstant(NEXT_DAY_START.minus(MS));
        mockMvc.perform(byEntryCode(usher, late, entryCodeOf(alice, inTime))).andExpect(status().isOk());
        clock.setInstant(NEXT_DAY_START);
        expectProblem(mockMvc.perform(byEntryCode(usher, late, entryCodeOf(bada, tooLate))), 409, "CHECK_IN_CLOSED");
        assertThat(staff.checkedInAt(tooLate)).isNull();
    }

    // ---- 도우미 ----

    private ResultActions expectListed() throws Exception {
        return mockMvc.perform(CheckInRequests.performances(usher)).andExpect(status().isOk());
    }

    private long performanceAt(long venue, Instant startsAt) {
        Long id = jdbcTemplate.queryForObject("SELECT id FROM performances WHERE venue_id = ? AND starts_at = ?", Long.class, venue,
                Timestamp.from(startsAt));
        assertThat(id).as("%s 회차", startsAt).isNotNull();
        return id;
    }

    private List<Long> seatsOf(long performanceId) {
        return jdbcTemplate.queryForList("SELECT id FROM seats WHERE performance_id = ? ORDER BY seat_row, seat_number", Long.class, performanceId);
    }

    private long reserve(long userId, long performanceId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performanceId, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    /** 예매 상세 API의 entryCode(주인만 볼 수 있다). */
    private String entryCodeOf(long owner, long reservationId) throws Exception {
        MvcResult result = mockMvc.perform(detail(owner, reservationId)).andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.entryCode");
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
