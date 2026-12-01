package com.curtaincall.performance.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;

import com.curtaincall.support.HoldRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.ReservationRequests;
import com.curtaincall.support.TestPerformances;
import com.jayway.jsonpath.JsonPath;

/**
 * 작품별 공연 목록 {@code GET /api/works}(spec 6.12, Issue #126)의 회차마다의 남은 좌석 수와 전체 좌석 수.
 *
 * <ul>
 *   <li>{@code remainingSeats}: 그 회차의 좌석 중 API 상태(spec 2.2)가 AVAILABLE인 좌석 수. 빈 좌석과 만료된 선점(R3)의 좌석은 들고,
 *       유효한 선점의 좌석과 판매된 좌석은 빠진다. 해제한 선점과 취소한 예매(R9)의 좌석은 다시 든다. 요청 때의 서버 시계로 판정한다.</li>
 *   <li>{@code totalSeats}: 좌석 상태와 관계없이 그 회차의 좌석 수.</li>
 * </ul>
 *
 * <p>선점·결제·해제·취소는 실제 API로 만든다(저장 상태와 holdId를 SQL로 꾸미지 않는다). 시각은 테스트 시계로 옮긴다(기본 2026-12-01T10:00:00Z).
 */
class WorkRemainingSeatsApiTest extends IntegrationTest {

    private static final String WORKS = "/api/works";
    /** 시계의 기본 시각보다 뒤이고, 취소 마감(시작 20분 전)보다 한참 앞이다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Duration HOLD_VALIDITY = Duration.ofMinutes(5);

    @Autowired
    private TestPerformances performances;

    @Test
    @DisplayName("WorkPerformance는 id·startsAt·venue·price에 remainingSeats·totalSeats를 더한다")
    void performanceHasSeatCounts() throws Exception {
        long venue = performances.createVenue("좌석수홀");
        long work = performances.createWork("좌석수 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        addSeats(performance, "A", 3);

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].performances[0].id").value(performance))
                .andExpect(jsonPath("$[0].performances[0].remainingSeats").value(3))
                .andExpect(jsonPath("$[0].performances[0].totalSeats").value(3));
    }

    @Test
    @DisplayName("R3: 빈 좌석과 만료된 선점의 좌석은 남은 좌석에 들고, 유효한 선점의 좌석과 판매된 좌석은 빠진다. 전체 좌석 수는 상태와 관계없다")
    void remainingCountsAvailableAndExpiredButNotHeldOrSold() throws Exception {
        long buyer = testUsers.create("buyer", "buyer-password");
        long expiring = testUsers.create("expiring", "expiring-password");
        long holder = testUsers.create("holder", "holder-password");
        long venue = performances.createVenue("상태홀");
        long work = performances.createWork("상태 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        List<Long> seats = addSeats(performance, "A", 8);

        // 판매 2석(SOLD), 곧 만료될 선점 2석, 그 뒤의 유효한 선점 1석, 빈 좌석 3석.
        pay(buyer, hold(buyer, performance, seats.get(0), seats.get(1)));
        hold(expiring, performance, seats.get(2), seats.get(3));
        clock.setInstant(clock.instant().plus(HOLD_VALIDITY));
        hold(holder, performance, seats.get(4));

        expectSeatCounts(performance, 5, 8);
    }

    @Test
    @DisplayName("R3: 만료 시각 1초 전에는 선점의 좌석이 남은 좌석에서 빠지고, 만료 시각과 같은 시각부터 든다")
    void expiryBoundary() throws Exception {
        long user = testUsers.create("holder", "holder-password");
        long venue = performances.createVenue("경계홀");
        long work = performances.createWork("경계 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        List<Long> seats = addSeats(performance, "A", 4);
        hold(user, performance, seats.get(0), seats.get(1));
        Instant expiresAt = clock.instant().plus(HOLD_VALIDITY);

        clock.setInstant(expiresAt.minusSeconds(1));
        expectSeatCounts(performance, 2, 4);

        clock.setInstant(expiresAt);
        expectSeatCounts(performance, 4, 4);
    }

    @Test
    @DisplayName("R3: 만료된 선점의 좌석을 다른 사용자가 새로 선점하면 다시 빠진다")
    void expiredSeatTakenAgainIsExcluded() throws Exception {
        long first = testUsers.create("first", "first-password");
        long second = testUsers.create("second", "second-password");
        long venue = performances.createVenue("덮어쓰기홀");
        long work = performances.createWork("덮어쓰기 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        List<Long> seats = addSeats(performance, "A", 3);
        hold(first, performance, seats.get(0));
        clock.setInstant(clock.instant().plus(HOLD_VALIDITY));
        expectSeatCounts(performance, 3, 3);

        hold(second, performance, seats.get(0));

        expectSeatCounts(performance, 2, 3);
    }

    @Test
    @DisplayName("해제한 선점의 좌석은 다시 남은 좌석에 든다")
    void releasedSeatsComeBack() throws Exception {
        long user = testUsers.create("releaser", "releaser-password");
        long venue = performances.createVenue("해제홀");
        long work = performances.createWork("해제 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        List<Long> seats = addSeats(performance, "A", 4);
        long holdId = hold(user, performance, seats.get(0), seats.get(1), seats.get(2));
        expectSeatCounts(performance, 1, 4);

        mockMvc.perform(HoldRequests.release(user, holdId)).andExpect(status().isNoContent());

        expectSeatCounts(performance, 4, 4);
    }

    @Test
    @DisplayName("R9: 취소한 예매의 좌석은 다시 남은 좌석에 든다")
    void canceledReservationSeatsComeBack() throws Exception {
        long user = testUsers.create("canceler", "canceler-password");
        long venue = performances.createVenue("취소홀");
        long work = performances.createWork("취소 작품", null);
        long performance = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        List<Long> seats = addSeats(performance, "A", 4);
        long reservationId = pay(user, hold(user, performance, seats.get(0), seats.get(1)));
        expectSeatCounts(performance, 2, 4);

        mockMvc.perform(ReservationRequests.cancel(user, reservationId)).andExpect(status().isNoContent());

        expectSeatCounts(performance, 4, 4);
    }

    @Test
    @DisplayName("회차마다 그 회차의 좌석만 센다(같은 작품의 다른 회차, 다른 작품의 회차). 좌석이 없는 회차는 0/0이다")
    void countsArePerPerformance() throws Exception {
        long user = testUsers.create("counter", "counter-password");
        long hall = performances.createVenue("세기홀");
        long annex = performances.createVenue("세기홀 2관");
        long work = performances.createWork("세기 작품", null);
        long other = performances.createWork("다른 작품", null);
        long first = performances.createPerformanceOfWork(work, hall, STARTS_AT, 30000);
        long second = performances.createPerformanceOfWork(work, hall, STARTS_AT.plus(Duration.ofDays(1)), 30000);
        long empty = performances.createPerformanceOfWork(work, annex, STARTS_AT.plus(Duration.ofDays(2)), 30000);
        long otherWork = performances.createPerformanceOfWork(other, annex, STARTS_AT.plus(Duration.ofDays(3)), 30000);
        List<Long> firstSeats = addSeats(first, "A", 3);
        addSeats(second, "A", 5);
        addSeats(otherWork, "B", 2);
        hold(user, first, firstSeats.get(0));

        mockMvc.perform(get(WORKS))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].performances[*].id", contains(asInt(first), asInt(second), asInt(empty))))
                .andExpect(jsonPath("$[0].performances[*].remainingSeats", contains(2, 5, 0)))
                .andExpect(jsonPath("$[0].performances[*].totalSeats", contains(3, 5, 0)))
                .andExpect(jsonPath("$[1].performances[*].id", contains(asInt(otherWork))))
                .andExpect(jsonPath("$[1].performances[*].remainingSeats", contains(2)))
                .andExpect(jsonPath("$[1].performances[*].totalSeats", contains(2)));
    }

    /**
     * 남은 좌석 수는 같은 시각의 공연 상세(spec 6.3)에서 AVAILABLE로 보이는 좌석 수와 같고, 전체 좌석 수는 상세의 좌석 수와 같다.
     * 판매·유효한 선점·만료된 선점·해제·덮어쓴 선점이 섞인 두 회차를 여러 시각(첫 선점의 만료 1초 전, 만료 시각, 두 번째 선점의 만료 시각)에 맞춰 본다.
     */
    @Test
    @DisplayName("R3: 남은 좌석 수는 같은 시각의 공연 상세(6.3)에서 AVAILABLE인 좌석 수와 같고, 전체 좌석 수는 상세의 좌석 수와 같다")
    void matchesAvailableSeatsOfPerformanceDetail() throws Exception {
        long buyer = testUsers.create("buyer", "buyer-password");
        long early = testUsers.create("early", "early-password");
        long late = testUsers.create("late", "late-password");
        long venue = performances.createVenue("맞춤홀");
        long annex = performances.createVenue("맞춤홀 2관");
        long work = performances.createWork("맞춤 작품", null);
        long hall = performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);
        long small = performances.createPerformanceOfWork(work, annex, STARTS_AT.plus(Duration.ofHours(1)), 25000);
        List<Long> hallSeats = addSeats(hall, "A", 10);
        List<Long> smallSeats = addSeats(small, "B", 4);

        pay(buyer, hold(buyer, hall, hallSeats.get(0), hallSeats.get(1), hallSeats.get(2)));
        long released = hold(buyer, small, smallSeats.get(0));
        mockMvc.perform(HoldRequests.release(buyer, released)).andExpect(status().isNoContent());
        hold(early, hall, hallSeats.get(3), hallSeats.get(4));
        hold(early, small, smallSeats.get(1), smallSeats.get(2));
        Instant earlyExpiry = clock.instant().plus(HOLD_VALIDITY);
        clock.setInstant(clock.instant().plus(Duration.ofMinutes(2)));
        hold(late, hall, hallSeats.get(5));
        Instant lateExpiry = clock.instant().plus(HOLD_VALIDITY);

        for (Instant at : List.of(earlyExpiry.minusSeconds(1), earlyExpiry, lateExpiry.minusSeconds(1), lateExpiry)) {
            clock.setInstant(at);
            Map<Long, int[]> fromWorks = seatCountsFromWorks();
            for (long performance : List.of(hall, small)) {
                assertThat(fromWorks.get(performance))
                        .as("%s의 회차 %d", at, performance)
                        .containsExactly(availableInDetail(performance), seatsInDetail(performance));
            }
        }
        // 맞춰 본 시각마다 실제로 다른 값이었는지(모두 같은 값끼리 비교하지 않았는지) 마지막 시각의 값으로 확인한다.
        assertThat(seatCountsFromWorks().get(hall)).containsExactly(7, 10);
    }

    private List<Long> addSeats(long performance, String row, int count) {
        List<Long> seats = new java.util.ArrayList<>();
        for (int number = 1; number <= count; number++) {
            seats.add(performances.addSeat(performance, row, number, 1, number));
        }
        return seats;
    }

    private long hold(long user, long performance, long... seats) throws Exception {
        MvcResult result = mockMvc.perform(HoldRequests.hold(user, performance, seats)).andExpect(status().isCreated()).andReturn();
        return HoldRequests.holdId(result);
    }

    private long pay(long user, long holdId) throws Exception {
        MvcResult result = mockMvc.perform(PaymentRequests.pay(user, holdId)).andExpect(status().isCreated()).andReturn();
        return PaymentRequests.reservationId(result);
    }

    private void expectSeatCounts(long performance, int remaining, int total) throws Exception {
        assertThat(seatCountsFromWorks().get(performance)).containsExactly(remaining, total);
    }

    /** 작품 목록의 회차 id → {remainingSeats, totalSeats}. */
    private Map<Long, int[]> seatCountsFromWorks() throws Exception {
        String body = mockMvc.perform(get(WORKS)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> items = JsonPath.read(body, "$[*].performances[*]");
        Map<Long, int[]> counts = new LinkedHashMap<>();
        for (Map<String, Object> item : items) {
            counts.put(((Number) item.get("id")).longValue(),
                    new int[] {intOf(item.get("remainingSeats")), intOf(item.get("totalSeats"))});
        }
        return counts;
    }

    private int availableInDetail(long performance) throws Exception {
        List<String> statuses = JsonPath.read(detail(performance), "$.seats[*].status");
        return (int) statuses.stream().filter("AVAILABLE"::equals).count();
    }

    private int seatsInDetail(long performance) throws Exception {
        List<Object> seats = JsonPath.read(detail(performance), "$.seats[*]");
        return seats.size();
    }

    private String detail(long performance) throws Exception {
        return mockMvc.perform(get("/api/performances/{performanceId}", performance))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    /** 항목이 없으면(아직 구현 전) 테스트가 값 비교로 실패하게 -1을 둔다. */
    private static int intOf(Object value) {
        return value instanceof Number number ? number.intValue() : -1;
    }

    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
