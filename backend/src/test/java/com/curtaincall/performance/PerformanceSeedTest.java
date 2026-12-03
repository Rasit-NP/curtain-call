package com.curtaincall.performance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.curtaincall.performance.application.PerformanceGenerator;
import com.curtaincall.performance.domain.PerformanceSchedule;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.SeedFiles;
import com.jayway.jsonpath.JsonPath;

/**
 * 공연장·배치·공연·좌석 시드(spec 2.5). test 프로필은 시드를 넣지 않으므로 테스트마다 테이블을 비운 뒤 {@code db/seed}의 시드
 * 파일을 직접 실행한다(결정 0036과 같은 방식). local·e2e의 시드는 시드 파일과 공연 주기 생성을 합친 것이므로(Issue #73, 결정 0235)
 * 그 뒤 생성기도 부른다. 서버가 뜰 때와 E2E 초기화가 같은 순서로 넣는다.
 *
 * <p>시드 값은 샘플 데이터다. 제목·개수 같은 값이 아니라 spec 2.5의 최소 조건과 Issue #35가 정한 성질(공연 좌석은 공연장
 * 배치와 같고, 공연장마다 배치가 다르며, 통로나 빈자리가 있는 배치가 있음)만 확인한다.
 */
class PerformanceSeedTest extends IntegrationTest {

    private static final int MIN_PERFORMANCES = 2;
    private static final int MIN_AVAILABLE_SEATS = 5;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PerformanceGenerator generator;

    @BeforeEach
    void applySeed() throws IOException {
        SeedFiles.apply(dataSource);
        generator.generateUpcoming();
    }

    @Test
    @DisplayName("시드를 실제 스키마에서 실행하면 공연이 2개 이상이고, 공연 상세마다 빈 좌석(AVAILABLE)이 5석 이상이다")
    void seedMeetsSpecMinimum() throws Exception {
        assertSpecMinimum();
    }

    @Test
    @DisplayName("R7: 시드 파일의 고정 일시가 모두 지난 뒤에도(2028년) 시드를 넣으면 시작 전 공연으로 최소 조건을 만족한다(날짜와 상관없이 E2E가 돈다)")
    void seedMeetsSpecMinimumAfterFixedDatesPass() throws Exception {
        databaseCleaner.truncateAllTables();
        clock.setInstant(Instant.parse("2028-03-01T00:00:00Z"));
        SeedFiles.apply(dataSource);
        generator.generateUpcoming();
        Integer fixedSeedStarted = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM performances WHERE starts_at <= ?", Integer.class, Timestamp.from(clock.instant()));
        assertThat(fixedSeedStarted).as("시드 파일의 공연(이미 시작함)").isPositive();

        assertSpecMinimum();
    }

    /** spec 2.5 최소 조건을 공연 목록·상세 API로 본다: 공연 2개 이상, 공연 상세마다 빈 좌석 5석 이상. 목록에는 시작 전 공연만 나온다(R7). */
    private void assertSpecMinimum() throws Exception {
        String list = mockMvc.perform(get("/api/performances"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(list, "$[*].id");
        assertThat(ids).hasSizeGreaterThanOrEqualTo(MIN_PERFORMANCES);

        for (Number id : ids) {
            String detail = mockMvc.perform(get("/api/performances/{performanceId}", id.longValue()))
                    .andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            List<String> available = JsonPath.read(detail, "$.seats[?(@.status == 'AVAILABLE')].status");
            assertThat(available).as("공연 %s의 빈 좌석 수", id).hasSizeGreaterThanOrEqualTo(MIN_AVAILABLE_SEATS);
        }
    }

    @Test
    @DisplayName("시드의 모든 공연(시드 파일의 고정 일시 공연과 공연 주기 생성이 만든 공연)은 작품을 가리키고, 그 작품에는 포스터 경로가 있다(Issue #83, #96)")
    void everySeedPerformanceHasWorkWithPoster() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM performances", Integer.class)).isPositive();
        assertThat(jdbcTemplate.queryForList("SELECT id FROM performances WHERE work_id IS NULL", Long.class)).as("작품이 없는 공연").isEmpty();
        assertThat(jdbcTemplate.queryForList("""
                SELECT w.title FROM works w WHERE w.poster_url IS NULL
                  AND EXISTS (SELECT 1 FROM performances p WHERE p.work_id = w.id)""", String.class)).as("포스터가 없는 작품").isEmpty();
        // 포스터 파일은 프론트엔드에 있다. 공연 주기 생성의 작품 포스터는 PosterFilesTest가 파일이 있는지 본다. 시드 파일의 작품도 그 포스터만 쓴다.
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT poster_url FROM works WHERE poster_url IS NOT NULL", String.class))
                .isSubsetOf(PerformanceSchedule.productions().stream().map(PerformanceSchedule.Production::posterUrl).toList());
    }

    @Test
    @DisplayName("R12: 시드 뒤 모든 작품에 1 이상의 입장 인원이 있고, 한 작품만 나머지보다 작다(인기 공연, 제목에 기대지 않는다, spec 2.5, 결정 0613)")
    void everySeedWorkHasAdmissionCapacityAndOnlyOneIsSmall() {
        List<Integer> capacities = jdbcTemplate.queryForList("SELECT admission_capacity FROM works ORDER BY admission_capacity", Integer.class);
        assertThat(capacities).hasSizeGreaterThanOrEqualTo(2).allSatisfy(capacity -> assertThat(capacity).isPositive());
        int smallest = capacities.getFirst();
        assertThat(capacities.stream().filter(capacity -> capacity == smallest)).as("가장 작은 입장 인원의 작품").hasSize(1);
        assertThat(capacities.subList(1, capacities.size())).as("나머지 작품").containsOnly(capacities.getLast());
    }

    @Test
    @DisplayName("R12: E2E 초기화처럼 시드를 비우고 다시 넣어도 한 작품만 입장 인원이 작다(작품 시드가 기본값으로 넣은 뒤 시드가 바꾼다)")
    void admissionCapacityIsRestoredWhenSeedIsReapplied() throws IOException {
        databaseCleaner.truncateAllTables();
        SeedFiles.apply(dataSource);
        generator.generateUpcoming();

        everySeedWorkHasAdmissionCapacityAndOnlyOneIsSmall();
    }

    @Test
    @DisplayName("시드의 작품별 공연 목록(GET /api/works)에는 작품이 2개 이상이고, 작품마다 시작 전 회차가 있다(Issue #96)")
    void seedHasSeveralWorks() throws Exception {
        String works = mockMvc.perform(get("/api/works"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(works, "$[*].id");
        assertThat(ids).hasSizeGreaterThanOrEqualTo(2);
        List<Integer> performanceCounts = JsonPath.read(works, "$[*].performances.length()");
        assertThat(performanceCounts).allSatisfy(count -> assertThat(count).isPositive());
    }

    @Test
    @DisplayName("시드의 공연 좌석은 그 공연장의 배치와 같다(row·number·gridRow·gridColumn이 하나도 빠지거나 더해지지 않는다)")
    void performanceSeatsMatchVenueLayout() {
        Integer performancesWithoutSeats = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM performances p
                WHERE NOT EXISTS (SELECT 1 FROM seats s WHERE s.performance_id = p.id)""", Integer.class);
        assertThat(performancesWithoutSeats).isZero();

        // 공연 좌석에만 있는 것과 공연장 배치에만 있는 것을 모두 센다.
        Integer mismatches = jdbcTemplate.queryForObject("""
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
                ) AS diff""", Integer.class);
        assertThat(mismatches).isZero();
    }

    @Test
    @DisplayName("시드에는 배치가 서로 다른 공연장이 2개 이상 있고, 격자 안에 좌석이 없는 칸(통로나 빈자리)이 있는 배치가 있다")
    void venueLayoutsDifferAndHaveGaps() {
        Integer distinctLayouts = jdbcTemplate.queryForObject("""
                SELECT count(DISTINCT layout) FROM (
                    SELECT string_agg(seat_row || '-' || seat_number || '@' || grid_row || ',' || grid_column, ' '
                                      ORDER BY grid_row, grid_column) AS layout
                    FROM venue_seats GROUP BY venue_id
                ) AS layouts""", Integer.class);
        assertThat(distinctLayouts).isGreaterThanOrEqualTo(2);

        Integer venuesWithGaps = jdbcTemplate.queryForObject("""
                SELECT count(*) FROM (
                    SELECT venue_id FROM venue_seats GROUP BY venue_id
                    HAVING count(*) < max(grid_row) * max(grid_column)
                ) AS gapped""", Integer.class);
        assertThat(venuesWithGaps).isPositive();
    }
}
