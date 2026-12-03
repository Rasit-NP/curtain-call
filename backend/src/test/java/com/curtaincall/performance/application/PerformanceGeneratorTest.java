package com.curtaincall.performance.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.curtaincall.performance.domain.PerformanceSchedule;
import com.curtaincall.performance.domain.PerformanceSchedule.PlannedPerformance;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPerformances;
import com.jayway.jsonpath.JsonPath;

/**
 * 공연 주기 생성(Issue #73): 고정한 시계로 앞으로 {@link PerformanceSchedule#DAYS_AHEAD}일의 공연이 생기고, 다시 돌려도 중복이 생기지 않으며,
 * 공연 좌석이 공연장 배치대로 생기는지 실제 DB(Testcontainers)에서 본다. test 프로필은 스케줄러를 켜지 않으므로 생성기를 직접 부른다.
 */
class PerformanceGeneratorTest extends IntegrationTest {

    private static final ZoneId KOREA = ZoneId.of("Asia/Seoul");

    @Autowired
    private PerformanceGenerator generator;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long hall;
    private long attic;

    @BeforeEach
    void createVenuesWithLayouts() {
        // 세로 통로가 있는 2줄 배치와, 양 끝이 빈자리인 배치. 공연 좌석이 이 배치를 그대로 복사하는지 본다.
        hall = performances.createVenue("생성홀");
        for (String row : List.of("A", "B")) {
            int gridRow = row.equals("A") ? 1 : 2;
            for (int number = 1; number <= 4; number++) {
                performances.addVenueSeat(hall, row, number, gridRow, number <= 2 ? number : number + 1);
            }
        }
        attic = performances.createVenue("생성 다락");
        for (int number = 1; number <= 3; number++) {
            performances.addVenueSeat(attic, "A", number, 1, number + 1);
        }
    }

    @Test
    @DisplayName("고정한 시계로 돌리면 공연장마다 한국 시간 내일부터 DAYS_AHEAD일의 공연이 하루 하나씩 생기고, 만든 수를 돌려준다")
    void createsPerformancesForComingDays() {
        int created = generator.generateUpcoming();

        int expected = PerformanceSchedule.DAYS_AHEAD * 2;
        assertThat(created).isEqualTo(expected);
        assertThat(count("SELECT count(*) FROM performances")).isEqualTo(expected);
        LocalDate today = LocalDate.ofInstant(clock.instant(), KOREA);
        for (long venue : List.of(hall, attic)) {
            List<LocalDate> dates = jdbcTemplate.queryForList(
                    "SELECT starts_at FROM performances WHERE venue_id = ? ORDER BY starts_at", Timestamp.class, venue)
                    .stream().map(startsAt -> LocalDate.ofInstant(startsAt.toInstant(), KOREA)).toList();
            assertThat(dates).as("공연장 %d의 공연 날짜", venue)
                    .containsExactlyElementsOf(today.plusDays(1).datesUntil(today.plusDays(PerformanceSchedule.DAYS_AHEAD + 1)).toList());
        }
        assertThat(count("SELECT count(*) FROM performances WHERE starts_at <= ?", Timestamp.from(clock.instant())))
                .as("이미 시작한 공연").isZero();
    }

    @Test
    @DisplayName("만든 공연은 작품을 가리키고, 작품에는 포스터 경로가 있다('작은 방의 햄릿'은 /posters/small-room-hamlet.svg, '다락방의 갈매기'는 /posters/attic-seagull.svg)")
    void createdPerformancesHavePosters() {
        generator.generateUpcoming();

        assertThat(jdbcTemplate.queryForList("""
                SELECT DISTINCT w.title || ' ' || w.poster_url FROM performances p JOIN works w ON w.id = p.work_id ORDER BY 1""", String.class))
                .containsExactly("다락방의 갈매기 /posters/attic-seagull.svg", "작은 방의 햄릿 /posters/small-room-hamlet.svg");
        assertThat(count("SELECT count(*) FROM performances WHERE work_id IS NULL")).isZero();
    }

    @Test
    @DisplayName("작품은 제목마다 하나만 만들고(공연장의 회차가 모두 한 작품을 가리킴), 다시 돌리거나 다음 날 돌려도 작품이 늘지 않는다(Issue #96)")
    void worksAreCreatedOncePerTitle() {
        generator.generateUpcoming();
        List<Map<String, Object>> worksBefore = jdbcTemplate.queryForList("SELECT * FROM works ORDER BY id");
        assertThat(worksBefore).hasSize(2);
        for (long venue : List.of(hall, attic)) {
            assertThat(count("SELECT count(DISTINCT work_id) FROM performances WHERE venue_id = ?", venue)).as("공연장 %d의 작품 수", venue).isEqualTo(1);
        }

        generator.generateUpcoming();
        clock.advance(Duration.ofDays(1));
        generator.generateUpcoming();

        assertThat(jdbcTemplate.queryForList("SELECT * FROM works ORDER BY id")).isEqualTo(worksBefore);
    }

    @Test
    @DisplayName("같은 제목의 작품이 이미 있으면(배포 서버에서 옮겨진 작품) 그 작품을 쓰고 새로 만들지 않는다. 그 작품의 포스터는 건드리지 않는다(Issue #96)")
    void existingWorkWithSameTitleIsReused() {
        long existing = performances.createWork("작은 방의 햄릿", "/posters/moved.svg");

        generator.generateUpcoming();

        assertThat(count("SELECT count(*) FROM works WHERE title = '작은 방의 햄릿'")).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM performances WHERE venue_id = ? AND work_id = ?", hall, existing))
                .isEqualTo(PerformanceSchedule.DAYS_AHEAD);
        assertThat(jdbcTemplate.queryForObject("SELECT poster_url FROM works WHERE id = ?", String.class, existing)).isEqualTo("/posters/moved.svg");
    }

    @Test
    @DisplayName("R12: 공연 주기 생성이 새로 만드는 작품의 입장 인원은 일정표의 값이고, 한 작품만 나머지보다 작다(결정 0613)")
    void createdWorksHaveScheduledAdmissionCapacity() {
        for (int i = 2; i < PerformanceSchedule.productions().size(); i++) {
            long venue = performances.createVenue("입장 인원 " + i + "관");
            performances.addVenueSeat(venue, "A", 1, 1, 1);
        }

        generator.generateUpcoming();

        assertThat(jdbcTemplate.queryForList("SELECT title || ' ' || admission_capacity FROM works ORDER BY id", String.class))
                .containsExactlyElementsOf(PerformanceSchedule.productions().stream()
                        .map(production -> production.title() + " " + production.admissionCapacity()).toList());
        List<Integer> capacities = PerformanceSchedule.productions().stream().map(PerformanceSchedule.Production::admissionCapacity).sorted().toList();
        assertThat(capacities.getFirst()).isPositive().isLessThan(capacities.get(1));
        assertThat(capacities.subList(1, capacities.size())).containsOnly(capacities.getLast());
    }

    @Test
    @DisplayName("공연장이 작품 수만큼 있으면 작품마다 공연장 하나씩 회차가 생기고, 모든 작품에 포스터가 있다(Issue #96)")
    void everyProductionGetsVenueAndPoster() {
        for (int i = 2; i < PerformanceSchedule.productions().size(); i++) {
            long venue = performances.createVenue("생성 " + i + "관");
            performances.addVenueSeat(venue, "A", 1, 1, 1);
        }

        generator.generateUpcoming();

        assertThat(jdbcTemplate.queryForList("""
                SELECT w.title || ' ' || w.poster_url FROM works w
                WHERE EXISTS (SELECT 1 FROM performances p WHERE p.work_id = w.id) ORDER BY w.id""", String.class))
                .containsExactlyElementsOf(PerformanceSchedule.productions().stream()
                        .map(production -> production.title() + " " + production.posterUrl()).toList());
    }

    @Test
    @DisplayName("공연 좌석은 그 공연장 배치와 같고(row·number·gridRow·gridColumn이 빠지거나 더해지지 않는다) 모두 AVAILABLE이며 선점이 없다")
    void seatsCopyVenueLayout() {
        generator.generateUpcoming();

        assertThat(count("""
                SELECT count(*) FROM performances p
                WHERE NOT EXISTS (SELECT 1 FROM seats s WHERE s.performance_id = p.id)""")).as("좌석이 없는 공연").isZero();
        assertThat(count("""
                SELECT count(*) FROM (
                    (SELECT p.id, s.seat_row, s.seat_number, s.grid_row, s.grid_column
                       FROM performances p JOIN seats s ON s.performance_id = p.id
                     EXCEPT
                     SELECT p.id, v.seat_row, v.seat_number, v.grid_row, v.grid_column
                       FROM performances p JOIN venue_seats v ON v.venue_id = p.venue_id)
                    UNION ALL
                    (SELECT p.id, v.seat_row, v.seat_number, v.grid_row, v.grid_column
                       FROM performances p JOIN venue_seats v ON v.venue_id = p.venue_id
                     EXCEPT
                     SELECT p.id, s.seat_row, s.seat_number, s.grid_row, s.grid_column
                       FROM performances p JOIN seats s ON s.performance_id = p.id)
                ) AS mismatches""")).as("배치와 다른 좌석").isZero();
        assertThat(count("SELECT count(*) FROM seats")).isEqualTo(PerformanceSchedule.DAYS_AHEAD * (8 + 3));
        assertThat(count("SELECT count(*) FROM seats WHERE status <> 'AVAILABLE' OR hold_id IS NOT NULL")).isZero();
    }

    @Test
    @DisplayName("같은 날 다시 돌려도 공연과 좌석이 늘지 않고(중복 없음) 0을 돌려준다")
    void rerunCreatesNothing() {
        generator.generateUpcoming();
        List<Map<String, Object>> performancesBefore = jdbcTemplate.queryForList("SELECT * FROM performances ORDER BY id");
        int seatsBefore = count("SELECT count(*) FROM seats");
        clock.advance(Duration.ofHours(1));

        int created = generator.generateUpcoming();

        assertThat(created).isZero();
        assertThat(jdbcTemplate.queryForList("SELECT * FROM performances ORDER BY id")).isEqualTo(performancesBefore);
        assertThat(count("SELECT count(*) FROM seats")).isEqualTo(seatsBefore);
    }

    @Test
    @DisplayName("다음 날 돌리면 새로 들어온 마지막 날의 공연만 공연장마다 하나씩 더한다")
    void nextDayAddsOnlyTheNewDay() {
        generator.generateUpcoming();
        clock.advance(Duration.ofDays(1));

        int created = generator.generateUpcoming();

        assertThat(created).isEqualTo(2);
        assertThat(count("SELECT count(*) FROM performances")).isEqualTo((PerformanceSchedule.DAYS_AHEAD + 1) * 2);
    }

    @Test
    @DisplayName("같은 공연장·시작 시각의 공연이 이미 있으면 건너뛴다: 그 공연(제목, 좌석 상태)은 그대로이고 같은 회차가 하나 더 생기지 않는다")
    void existingPerformanceAtSameSlotIsKept() {
        PlannedPerformance slot = PerformanceSchedule.plan(clock.instant(), List.of(hall, attic)).getFirst();
        long existing = performances.createPerformance("먼저 있던 공연", slot.venueId(), slot.startsAt(), 12000);
        long sold = performances.addSeat(existing, "A", 1, 1, 1, "SOLD");

        int created = generator.generateUpcoming();

        assertThat(created).isEqualTo(PerformanceSchedule.DAYS_AHEAD * 2 - 1);
        assertThat(count("SELECT count(*) FROM performances WHERE venue_id = ? AND starts_at = ?",
                slot.venueId(), Timestamp.from(slot.startsAt()))).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT w.title FROM performances p JOIN works w ON w.id = p.work_id WHERE p.id = ?", String.class, existing))
                .isEqualTo("먼저 있던 공연");
        assertThat(count("SELECT count(*) FROM seats WHERE performance_id = ?", existing)).isEqualTo(1);
        assertThat(holds.seatStatus(sold)).isEqualTo("SOLD");
    }

    @Test
    @DisplayName("나중에 더한 공연장도 다음 실행에서 공연이 생긴다")
    void venueAddedLaterGetsPerformances() {
        generator.generateUpcoming();
        long annex = performances.createVenue("생성 별관");
        performances.addVenueSeat(annex, "A", 1, 1, 1);

        int created = generator.generateUpcoming();

        assertThat(created).isEqualTo(PerformanceSchedule.DAYS_AHEAD);
        assertThat(count("SELECT count(*) FROM performances WHERE venue_id = ?", annex)).isEqualTo(PerformanceSchedule.DAYS_AHEAD);
    }

    @Test
    @DisplayName("만든 공연은 공연 목록에 나오고, 공연 상세에서 모든 좌석이 AVAILABLE로 보인다")
    void generatedPerformancesAreBookable() throws Exception {
        generator.generateUpcoming();

        String list = mockMvc.perform(get("/api/performances"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(list, "$[*].id");
        assertThat(ids).hasSize(PerformanceSchedule.DAYS_AHEAD * 2);
        String detail = mockMvc.perform(get("/api/performances/{performanceId}", ids.getFirst().longValue()))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<String> statuses = JsonPath.read(detail, "$.seats[*].status");
        assertThat(statuses).isNotEmpty().containsOnly("AVAILABLE");
    }

    @Test
    @DisplayName("공연장이 없으면 아무것도 만들지 않는다")
    void noVenuesNoPerformances() {
        databaseCleaner.truncateAllTables();

        assertThat(generator.generateUpcoming()).isZero();
        assertThat(count("SELECT count(*) FROM performances")).isZero();
    }

    private int count(String sql, Object... args) {
        Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
