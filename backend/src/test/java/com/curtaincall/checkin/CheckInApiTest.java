package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.CheckInRequests.byReservationNumber;
import static com.curtaincall.support.CheckInRequests.withBody;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.detail;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.checkin.application.CheckInService;
import com.curtaincall.support.CheckInRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestStaff;
import com.jayway.jsonpath.JsonPath;

/**
 * 직원의 입장 처리(Issue #175, R15, spec 2.7, 6.18, 결정 0700~0703·0710). 입장 코드나 예매번호로 그날 회차의 진짜 표를 한 번만 입장시킨다.
 *
 * <p>시각: 시계 기본값은 2026-12-01T10:00:00Z(한국 12월 1일 19:00)다. 공연은 한국 12월 1일 21:00(12:00Z)라 그날의 입장 가능 시간은
 * 2026-11-30T15:00:00Z(한국 0시)부터 2026-12-01T15:00:00Z(다음 날 0시) 전까지다. 값은 구현의 상수를 쓰지 않고 한국 시간을 UTC로 옮겨 적는다.
 * 권한(401·403)은 {@code StaffAuthorizationApiTest}, 동시에 오는 요청은 {@code CheckInConcurrencyTest}, 입장한 예매의 취소·선물은 {@code CheckedInReservationApiTest}가 본다.
 */
class CheckInApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-01 21:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-01T12:00:00Z");
    /** 한국 시간 2026-12-01 0시. */
    private static final Instant DAY_START = Instant.parse("2026-11-30T15:00:00Z");
    /** 한국 시간 2026-12-02 0시. */
    private static final Instant NEXT_DAY_START = Instant.parse("2026-12-01T15:00:00Z");
    private static final Duration MS = Duration.ofMillis(1);
    private static final int PRICE = 30000;
    private static final String MADE_UP_CODE = "CC1-0123456789ABCDEF0123456789ABCDEF";

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private TestStaff staff;

    @Autowired
    private CheckInService checkInService;

    private long alice;
    private long bada;
    /** 공연장 venue만 맡은 직원. */
    private long usher;
    /** 모든 공연장을 맡은 직원. */
    private long allUsher;
    private long venue;
    private long otherVenue;
    private long performance;
    /** 같은 공연장의 다음 날 회차. */
    private long nextDay;
    /** 다른 공연장의 같은 날 회차. */
    private long otherVenueToday;
    /** 좌석 A1~A8. seat[n]이 An이다. */
    private final long[] seat = new long[9];
    private long nextDaySeat;
    private long otherVenueSeat;

    @BeforeEach
    void createData() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        venue = performances.createVenue("입장홀");
        otherVenue = performances.createVenue("다른홀");
        usher = staff.createForVenues("usher", "안내원", venue);
        allUsher = staff.createAllVenues("all.usher", "모든안내원");
        performance = performances.createPerformance("입장 공연", venue, STARTS_AT, PRICE);
        for (int n = 1; n <= 8; n++) {
            seat[n] = performances.addSeat(performance, "A", n, 1, n);
        }
        nextDay = performances.createPerformance("입장 공연", venue, STARTS_AT.plus(Duration.ofDays(1)), PRICE);
        nextDaySeat = performances.addSeat(nextDay, "A", 1, 1, 1);
        otherVenueToday = performances.createPerformance("다른 공연", otherVenue, STARTS_AT, PRICE);
        otherVenueSeat = performances.addSeat(otherVenueToday, "B", 1, 1, 1);
    }

    // ---- 입장 처리(R15, spec 6.18) ----

    @Test
    @DisplayName("R15: 맡은 공연장의 그날 회차에서 입장 코드로 입장 처리하면 200 CheckIn(예매번호, 회차, 좌석, checkedInAt)이고, "
            + "예매에 입장 시각과 처리한 직원이 남으며 예매 상세·내 예매의 checkedInAt이 그 시각이다")
    void checkInByEntryCode() throws Exception {
        long reservation = reserve(alice, seat[2], seat[1]);
        String code = entryCodeOf(alice, reservation);
        Instant at = Instant.parse("2026-12-01T11:30:00Z");
        clock.setInstant(at);

        mockMvc.perform(byEntryCode(usher, performance, code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationNumber").value(payments.reservationNumber(reservation)))
                .andExpect(jsonPath("$.performance.id").value(performance))
                .andExpect(jsonPath("$.performance.title").value("입장 공연"))
                .andExpect(jsonPath("$.performance.venue").value("입장홀"))
                .andExpect(jsonPath("$.performance.startsAt").value("2026-12-01T12:00:00Z"))
                .andExpect(jsonPath("$.performance.price").value(PRICE))
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[1]), asInt(seat[2]))))
                .andExpect(jsonPath("$.seats[*].row", contains("A", "A")))
                .andExpect(jsonPath("$.seats[*].number", contains(1, 2)))
                .andExpect(jsonPath("$.checkedInAt").value("2026-12-01T11:30:00Z"))
                .andExpect(jsonPath("$.length()").value(4));

        assertThat(staff.checkedInAt(reservation)).isEqualTo(Timestamp.from(at));
        assertThat(staff.checkedInBy(reservation)).isEqualTo(usher);
        mockMvc.perform(detail(alice, reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedInAt").value("2026-12-01T11:30:00Z"))
                .andExpect(jsonPath("$.entryCode").value(code));
        mockMvc.perform(reservations(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].checkedInAt").value("2026-12-01T11:30:00Z"));
    }

    @Test
    @DisplayName("R15: 예매번호로 입장 처리해도 같다. 나눠 선물한 원래 예매의 번호는 남은 좌석의 예매를 입장시킨다(받는 사람의 예매는 그대로)")
    void checkInByReservationNumber() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3], seat[4]);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3], seat[4])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);

        mockMvc.perform(byReservationNumber(allUsher, performance, payments.reservationNumber(original)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reservationNumber").value(payments.reservationNumber(original)))
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[1]), asInt(seat[2]))))
                .andExpect(jsonPath("$.checkedInAt").value("2026-12-01T10:00:00Z"));

        assertThat(staff.checkedInBy(original)).isEqualTo(allUsher);
        assertThat(staff.checkedInAt(split)).isNull();
        mockMvc.perform(byReservationNumber(usher, performance, payments.reservationNumber(split)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[3]), asInt(seat[4]))));
    }

    @Test
    @DisplayName("R15: 한 번 입장 처리하면 그 예매의 좌석이 모두 입장한다(4석 예매의 CheckIn 좌석이 넷, 좌석 행 순서)")
    void checkInAdmitsEverySeat() throws Exception {
        long reservation = reserve(alice, seat[4], seat[1], seat[3], seat[2]);

        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, reservation)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[1]), asInt(seat[2]), asInt(seat[3]), asInt(seat[4]))));
        assertThat(staff.countCheckedIn()).isEqualTo(1);
    }

    @Test
    @DisplayName("R15: 입장 가능 시간: 공연 당일 한국 0시 1ms 전은 409 CHECK_IN_CLOSED, 0시는 200이다")
    void windowOpensAtKoreanMidnight() throws Exception {
        clock.setInstant(DAY_START.minus(Duration.ofHours(1)));
        long first = reserve(alice, seat[1]);
        long second = reserve(bada, seat[2]);

        clock.setInstant(DAY_START.minus(MS));
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, first))), 409, "CHECK_IN_CLOSED");
        assertThat(staff.checkedInAt(first)).isNull();

        clock.setInstant(DAY_START);
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(bada, second))).andExpect(status().isOk());
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, first))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("R15: 입장 가능 시간: 다음 날 한국 0시 1ms 전은 200, 다음 날 0시는 409 CHECK_IN_CLOSED다(공연은 이미 시작함)")
    void windowClosesAtNextKoreanMidnight() throws Exception {
        long first = reserve(alice, seat[1]);
        long second = reserve(bada, seat[2]);

        clock.setInstant(NEXT_DAY_START.minus(MS));
        String body = mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, first)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(Instant.parse(JsonPath.read(body, "$.checkedInAt"))).isEqualTo(NEXT_DAY_START.minus(MS));

        clock.setInstant(NEXT_DAY_START);
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(bada, second))), 409, "CHECK_IN_CLOSED");
        assertThat(staff.checkedInAt(second)).isNull();
    }

    @Test
    @DisplayName("R15: UTC 날짜와 한국 날짜가 다른 회차(한국 12월 2일 0시 30분)는 한국 날짜로 판정한다: 2026-12-01T14:59:59.999Z는 409 CHECK_IN_CLOSED, 15:00Z는 200")
    void windowUsesKoreanDate() throws Exception {
        long late = performances.createPerformance("자정 공연", venue, Instant.parse("2026-12-01T15:30:00Z"), PRICE);
        long lateSeat = performances.addSeat(late, "C", 1, 1, 1);
        long reservation = reserveAt(alice, late, lateSeat);

        clock.setInstant(NEXT_DAY_START.minus(MS));
        expectProblem(mockMvc.perform(byEntryCode(usher, late, entryCodeOf(alice, reservation))), 409, "CHECK_IN_CLOSED");
        clock.setInstant(NEXT_DAY_START);
        mockMvc.perform(byEntryCode(usher, late, entryCodeOf(alice, reservation))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("R7·R15: 공연이 시작한 뒤에도 그날이면 입장 처리가 200이다(시작 시각과 같은 시각, 시작 1시간 뒤)")
    void checkInAfterStart() throws Exception {
        long first = reserve(alice, seat[1]);
        long second = reserve(bada, seat[2]);

        clock.setInstant(STARTS_AT);
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, first)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.checkedInAt").value("2026-12-01T12:00:00Z"));
        clock.setInstant(STARTS_AT.plus(Duration.ofHours(1)));
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(bada, second)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.checkedInAt").value("2026-12-01T13:00:00Z"));
    }

    @ParameterizedTest
    @ValueSource(strings = {MADE_UP_CODE, "hello", "cc1-0123456789abcdef0123456789abcdef", "2026-1201-0000-0000"})
    @DisplayName("R15: 모르는 입장 코드(형식이 맞는 지어낸 값, 형식이 다른 글자, 소문자로 바꾼 값)는 404 TICKET_NOT_FOUND다")
    void unknownEntryCode(String value) throws Exception {
        reserve(alice, seat[1]);
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, value)), 404, "TICKET_NOT_FOUND");
        assertThat(staff.countCheckedIn()).isZero();
    }

    @Test
    @DisplayName("R15: 없는 예매번호는 404 TICKET_NOT_FOUND다")
    void unknownReservationNumber() throws Exception {
        reserve(alice, seat[1]);
        expectProblem(mockMvc.perform(byReservationNumber(usher, performance, "2026-1201-0000-0000")), 404, "TICKET_NOT_FOUND");
        assertThat(staff.countCheckedIn()).isZero();
    }

    @Test
    @DisplayName("R14·R15: 통째 선물 전 입장 코드는 409 TICKET_REPLACED이고 바뀐 예매에 입장을 기록하지 않는다. 새 입장 코드로는 입장한다")
    void retiredCodeAfterWholeGift() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        String before = entryCodeOf(alice, reservation);
        mockMvc.perform(gift(alice, reservation, "바다")).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(byEntryCode(usher, performance, before)), 409, "TICKET_REPLACED");
        assertThat(staff.checkedInAt(reservation)).isNull();
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(bada, reservation))).andExpect(status().isOk());
    }

    @Test
    @DisplayName("R14·R15: 나눠 선물 전 입장 코드는 409 TICKET_REPLACED이고 두 예매 모두 입장을 기록하지 않는다. 두 예매의 새 입장 코드로는 각각 입장한다")
    void retiredCodeAfterSplitGift() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3]);
        String before = entryCodeOf(alice, original);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3])).andExpect(status().isNoContent());
        long split = onlyReservationOf(bada);

        expectProblem(mockMvc.perform(byEntryCode(usher, performance, before)), 409, "TICKET_REPLACED");
        assertThat(staff.countCheckedIn()).isZero();
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, original)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[1]), asInt(seat[2]))));
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(bada, split)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.seats[*].id", contains(asInt(seat[3]))));
    }

    @Test
    @DisplayName("R15: 취소한 예매의 입장 코드·예매번호는 409 TICKET_CANCELED다")
    void canceledTicket() throws Exception {
        long reservation = reserve(alice, seat[1]);
        String code = entryCodeOf(alice, reservation);
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(byEntryCode(usher, performance, code)), 409, "TICKET_CANCELED");
        expectProblem(mockMvc.perform(byReservationNumber(usher, performance, payments.reservationNumber(reservation))), 409, "TICKET_CANCELED");
        assertThat(staff.checkedInAt(reservation)).isNull();
    }

    @Test
    @DisplayName("R15: 다른 회차의 표는 409 WRONG_PERFORMANCE이고 덧붙임 performance에 그 표의 회차(PerformanceSummary)가 있으며 입장을 기록하지 않는다")
    void wrongPerformance() throws Exception {
        long nextDayTicket = reserveAt(alice, nextDay, nextDaySeat);

        expectProblem(mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, nextDayTicket))), 409, "WRONG_PERFORMANCE")
                .andExpect(jsonPath("$.detail").value("다른 회차의 표입니다."))
                .andExpect(jsonPath("$.performance.id").value(nextDay))
                .andExpect(jsonPath("$.performance.title").value("입장 공연"))
                .andExpect(jsonPath("$.performance.venue").value("입장홀"))
                .andExpect(jsonPath("$.performance.startsAt").value("2026-12-02T12:00:00Z"))
                .andExpect(jsonPath("$.performance.price").value(PRICE))
                .andExpect(jsonPath("$.performance.length()").value(6));
        expectProblem(mockMvc.perform(byReservationNumber(usher, performance, payments.reservationNumber(nextDayTicket))), 409,
                "WRONG_PERFORMANCE").andExpect(jsonPath("$.performance.id").value(nextDay));
        assertThat(staff.checkedInAt(nextDayTicket)).isNull();
    }

    @Test
    @DisplayName("R15: 이미 입장한 표는 409 ALREADY_CHECKED_IN이고 덧붙임 checkedInAt이 처음 입장 시각이며 입장 기록은 그대로다(예매번호로 다시 해도 같다)")
    void alreadyCheckedIn() throws Exception {
        long reservation = reserve(alice, seat[1]);
        String code = entryCodeOf(alice, reservation);
        clock.setInstant(Instant.parse("2026-12-01T11:30:00Z"));
        mockMvc.perform(byEntryCode(usher, performance, code)).andExpect(status().isOk());

        clock.setInstant(Instant.parse("2026-12-01T11:31:00Z"));
        expectProblem(mockMvc.perform(byEntryCode(allUsher, performance, code)), 409, "ALREADY_CHECKED_IN")
                .andExpect(jsonPath("$.checkedInAt").value("2026-12-01T11:30:00Z"));
        expectProblem(mockMvc.perform(byReservationNumber(allUsher, performance, payments.reservationNumber(reservation))), 409,
                "ALREADY_CHECKED_IN").andExpect(jsonPath("$.checkedInAt").value("2026-12-01T11:30:00Z"));
        assertThat(staff.checkedInAt(reservation)).isEqualTo(Timestamp.from(Instant.parse("2026-12-01T11:30:00Z")));
        assertThat(staff.checkedInBy(reservation)).isEqualTo(usher);
    }

    @Test
    @DisplayName("R15: 시계가 나노초를 주어도(Linux) 200의 checkedInAt은 DB에 남은 시각(마이크로초)과 같다: 다시 찍은 409 ALREADY_CHECKED_IN, 예매 상세·내 예매의 checkedInAt이 모두 같은 값이다")
    void checkedInAtIsTheStoredInstantWithNanosecondClock() throws Exception {
        long reservation = reserve(alice, seat[1]);
        String code = entryCodeOf(alice, reservation);
        clock.setInstant(Instant.parse("2026-12-01T11:30:00.123456789Z"));
        String stored = "2026-12-01T11:30:00.123456Z";

        mockMvc.perform(byEntryCode(usher, performance, code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.checkedInAt").value(stored));

        clock.setInstant(Instant.parse("2026-12-01T11:31:00Z"));
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, code)), 409, "ALREADY_CHECKED_IN")
                .andExpect(jsonPath("$.checkedInAt").value(stored));
        mockMvc.perform(detail(alice, reservation)).andExpect(status().isOk()).andExpect(jsonPath("$.checkedInAt").value(stored));
        mockMvc.perform(reservations(alice)).andExpect(status().isOk()).andExpect(jsonPath("$[0].checkedInAt").value(stored));
        assertThat(staff.checkedInAt(reservation)).isEqualTo(Timestamp.from(Instant.parse(stored)));
    }

    @Test
    @DisplayName("R15: 없는 회차와 맡지 않은 공연장의 회차는 404 NOT_FOUND이고, 모든 공연장 직원은 다른 공연장의 회차도 입장 처리한다")
    void performanceNotFoundOrNotCovered() throws Exception {
        long ticket = reserveAt(alice, otherVenueToday, otherVenueSeat);
        String code = entryCodeOf(alice, ticket);

        expectProblem(mockMvc.perform(byEntryCode(usher, 999_999L, code)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(byEntryCode(usher, otherVenueToday, code)), 404, "NOT_FOUND");
        assertThat(staff.checkedInAt(ticket)).isNull();
        long both = staff.createForVenues("both", "두공연장", venue, otherVenue);
        mockMvc.perform(byEntryCode(both, otherVenueToday, code)).andExpect(status().isOk());
        long reservation = reserve(alice, seat[1]);
        mockMvc.perform(byEntryCode(allUsher, performance, entryCodeOf(alice, reservation))).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{}",
        "{\"entryCode\":null,\"reservationNumber\":null}",
        "{\"entryCode\":\"" + MADE_UP_CODE + "\",\"reservationNumber\":\"2026-1201-0000-0000\"}",
        "{\"entryCode\":\"\"}",
        "{\"entryCode\":123}",
        "{\"entryCode\":true}",
        "{\"reservationNumber\":\"\"}",
        "{\"reservationNumber\":\"20261201-0000-0000\"}",
        "{\"reservationNumber\":\"2026-1201-0000-000\"}",
        "{\"reservationNumber\":\"2026-1201-0000-0000 \"}",
        "{\"reservationNumber\":\"2026-1201-0000-000a\"}",
        "{\"reservationNumber\":20261201}",
        "[]",
        "not json"
    })
    @DisplayName("R15: 본문에 entryCode와 reservationNumber가 둘 다 있거나 둘 다 없거나, 빈 값·문자열이 아니거나, 예매번호 형식이 아니면 400 INVALID_INPUT이다")
    void invalidBody(String body) throws Exception {
        long reservation = reserve(alice, seat[1]);
        expectProblem(mockMvc.perform(withBody(usher, performance, body)), 400, "INVALID_INPUT");
        assertThat(staff.checkedInAt(reservation)).isNull();
    }

    @Test
    @DisplayName("R15: 입장 코드는 100자까지 받고(모르는 표라 404) 101자는 400 INVALID_INPUT이다")
    void entryCodeLength() throws Exception {
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, "A".repeat(100))), 404, "TICKET_NOT_FOUND");
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, "A".repeat(101))), 400, "INVALID_INPUT");
    }

    @Test
    @DisplayName("R15: 판정 순서: 400 → 회차 404 → CHECK_IN_CLOSED → TICKET_NOT_FOUND → TICKET_REPLACED → TICKET_CANCELED → WRONG_PERFORMANCE → ALREADY_CHECKED_IN(겹친 표마다 앞의 것)")
    void judgementOrder() throws Exception {
        long nextDayTicket = reserveAt(alice, nextDay, nextDaySeat);
        long canceledOther = reserveAt(bada, otherVenueToday, otherVenueSeat);
        mockMvc.perform(cancel(bada, canceledOther)).andExpect(status().isNoContent());
        long gifted = reserve(alice, seat[1]);
        String retired = entryCodeOf(alice, gifted);
        mockMvc.perform(gift(alice, gifted, "바다")).andExpect(status().isNoContent());
        mockMvc.perform(cancel(bada, gifted)).andExpect(status().isNoContent());
        long checkedInNextDay = reserveAt(bada, nextDay, performances.addSeat(nextDay, "A", 2, 1, 2));
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));
        mockMvc.perform(byEntryCode(usher, nextDay, entryCodeOf(bada, checkedInNextDay))).andExpect(status().isOk());
        clock.setInstant(Instant.parse("2026-12-01T11:00:00Z"));

        // 400은 회차보다 먼저다(없는 회차라도 본문이 잘못되면 400).
        expectProblem(mockMvc.perform(withBody(usher, 999_999L, "{}")), 400, "INVALID_INPUT");
        // 회차 404는 입장 시간보다 먼저다(맡지 않은 공연장의 다음 날 회차).
        long otherVenueNextDay = performances.createPerformance("다른 공연", otherVenue, STARTS_AT.plus(Duration.ofDays(1)), PRICE);
        expectProblem(mockMvc.perform(byEntryCode(usher, otherVenueNextDay, MADE_UP_CODE)), 404, "NOT_FOUND");
        // 입장 시간이 아닌 회차에서 모르는 표는 CHECK_IN_CLOSED다.
        expectProblem(mockMvc.perform(byEntryCode(usher, nextDay, MADE_UP_CODE)), 409, "CHECK_IN_CLOSED");
        // 지난 입장 코드인 예매가 취소됐어도 TICKET_REPLACED다.
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, retired)), 409, "TICKET_REPLACED");
        // 취소한 다른 회차의 표는 TICKET_CANCELED다.
        expectProblem(mockMvc.perform(byEntryCode(allUsher, performance, staff.entryCode(canceledOther))), 409, "TICKET_CANCELED");
        // 다른 회차에서 이미 입장한 표는 WRONG_PERFORMANCE다.
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(bada, checkedInNextDay))), 409, "WRONG_PERFORMANCE");
        expectProblem(mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, nextDayTicket))), 409, "WRONG_PERFORMANCE");
        assertThat(staff.countCheckedIn()).isEqualTo(1);
    }

    @Test
    @DisplayName("R15: 입장 처리는 좌석·선점·결제·사용자를 바꾸지 않는다(좌석 SOLD, 선점 PAID, 결제 행 그대로)")
    void checkInChangesOnlyReservation() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        long holdId = (long) payments.reservation(reservation).get("hold_id");
        Map<String, Object> paymentBefore = payments.paymentRowOfReservation(reservation);
        Map<String, Object> reservationBefore = payments.reservation(reservation);
        Long seatHoldBefore = holds.seatHoldId(seat[1]);
        toss.clearCalls();

        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, reservation))).andExpect(status().isOk());

        assertThat(holds.seatStatus(seat[1])).isEqualTo("SOLD");
        assertThat(holds.seatStatus(seat[2])).isEqualTo("SOLD");
        assertThat(holds.seatHoldId(seat[1])).isEqualTo(seatHoldBefore);
        assertThat(holds.holdStatus(holdId)).isEqualTo("PAID");
        assertThat(payments.paymentRowOfReservation(reservation)).isEqualTo(paymentBefore);
        assertThat(payments.reservation(reservation)).isEqualTo(reservationBefore);
        assertThat(toss.confirms().callCount() + toss.cancels().callCount() + toss.lookups().callCount()).isZero();
    }

    @Test
    @DisplayName("R2: 입장 처리는 보유 좌석 수를 바꾸지 않는다(2석을 입장 처리한 사용자는 같은 공연에서 3석 선점이 409 HOLD_LIMIT_EXCEEDED, 2석은 201)")
    void checkInKeepsHoldCount() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        mockMvc.perform(byEntryCode(usher, performance, entryCodeOf(alice, reservation))).andExpect(status().isOk());

        expectProblem(mockMvc.perform(hold(alice, performance, seat[3], seat[4], seat[5])), 409, "HOLD_LIMIT_EXCEEDED");
        mockMvc.perform(hold(alice, performance, seat[3], seat[4])).andExpect(status().isCreated());
    }

    // ---- 입장 처리할 회차(spec 6.18) ----

    @Test
    @DisplayName("입장 처리할 회차는 맡은 공연장의 그날(한국 날짜) 회차를 startsAt 오름차순(같으면 id)으로 주고, 시작한 회차를 넣으며 다음 날·전날·맡지 않은 공연장의 회차는 뺀다")
    void performancesToday() throws Exception {
        long early = performances.createPerformance("아침 공연", venue, DAY_START, PRICE);
        long sameTime = performances.createPerformance("같은 시각", performances.createVenue("세번째홀"), STARTS_AT, PRICE);
        long third = performances.createVenue("네번째홀");
        long lateNight = performances.createPerformance("늦은 공연", third, NEXT_DAY_START.minus(Duration.ofMinutes(1)), PRICE);
        performances.createPerformance("전날 공연", venue, DAY_START.minus(Duration.ofMinutes(1)), PRICE);
        long both = staff.createForVenues("both", "두공연장", venue, third);
        clock.setInstant(STARTS_AT.plus(Duration.ofMinutes(30)));

        mockMvc.perform(CheckInRequests.performances(usher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(early), asInt(performance))))
                .andExpect(jsonPath("$[1].title").value("입장 공연"))
                .andExpect(jsonPath("$[1].venue").value("입장홀"))
                .andExpect(jsonPath("$[1].startsAt").value("2026-12-01T12:00:00Z"))
                .andExpect(jsonPath("$[1].price").value(PRICE))
                .andExpect(jsonPath("$[1].length()").value(6));
        mockMvc.perform(CheckInRequests.performances(both))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(early), asInt(performance), asInt(lateNight))));
        List<Long> ordered = java.util.stream.Stream.of(performance, otherVenueToday, sameTime).sorted().toList();
        mockMvc.perform(CheckInRequests.performances(allUsher))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(early), asInt(ordered.get(0)), asInt(ordered.get(1)), asInt(ordered.get(2)),
                        asInt(lateNight))));
    }

    @Test
    @DisplayName("입장 처리할 회차가 없으면 []다(맡은 공연장에 그날 회차가 없음, 다음 날 0시에는 전날 회차가 빠짐)")
    void noPerformancesToday() throws Exception {
        long empty = staff.createForVenues("empty", "빈공연장", performances.createVenue("빈홀"));
        mockMvc.perform(CheckInRequests.performances(empty)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        clock.setInstant(NEXT_DAY_START.minus(MS));
        mockMvc.perform(CheckInRequests.performances(usher)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(performance))));
        clock.setInstant(NEXT_DAY_START);
        mockMvc.perform(CheckInRequests.performances(usher)).andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(nextDay))));
    }

    @Test
    @DisplayName("보안 설정을 지난 뒤 직원 행이 지워졌으면(직원이 아닌 사용자 id) 입장 처리할 회차는 빈 목록이다(서비스를 바로 부름)")
    void performancesTodayOfNonStaffIsEmpty() {
        assertThat(checkInService.performancesToday(usher)).isNotEmpty();
        assertThat(checkInService.performancesToday(alice)).isEmpty();
        staff.removeStaff(usher);
        assertThat(checkInService.performancesToday(usher)).isEmpty();
    }

    // ---- 도우미 ----

    private long reserve(long userId, long... seatIds) throws Exception {
        return reserveAt(userId, performance, seatIds);
    }

    private long reserveAt(long userId, long performanceId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performanceId, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    /** 예매 상세 API의 entryCode(주인만 볼 수 있다). */
    private String entryCodeOf(long owner, long reservationId) throws Exception {
        MvcResult result = mockMvc.perform(detail(owner, reservationId)).andExpect(status().isOk()).andReturn();
        return JsonPath.read(result.getResponse().getContentAsString(), "$.entryCode");
    }

    private long onlyReservationOf(long userId) throws Exception {
        String body = mockMvc.perform(reservations(userId)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$[*].id");
        assertThat(ids).hasSize(1);
        return ids.get(0).longValue();
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status)).andExpect(jsonPath("$.code").value(code));
    }

    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
