package com.curtaincall.testsupport;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.curtaincall.performance.application.PerformanceGenerator;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.SeedFiles;
import com.jayway.jsonpath.JsonPath;

/**
 * 입장 처리 시험 회차 {@code POST /api/test-support/check-in-performance}(Issue #175, spec 6.9, R15). e2e 프로필에서 토큰 없이 오늘(한국 날짜) 23:59 회차를
 * id가 가장 작은 공연장에 만든다. 시드와 공연 주기 생성으로 local·e2e의 처음 상태를 만든 뒤 부른다(TestDataResetApiTest와 같은 방식).
 */
@ActiveProfiles("e2e")
class CheckInTrialApiTest extends IntegrationTest {

    private static final String PATH = "/api/test-support/check-in-performance";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PerformanceGenerator performanceGenerator;

    @BeforeEach
    void applySeed() {
        SeedFiles.apply(dataSource);
        performanceGenerator.generateUpcoming();
    }

    @Test
    @DisplayName("토큰 없이 부르면 200 PerformanceSummary이고, 오늘(한국 날짜) 23:59 회차가 id가 가장 작은 공연장에 생긴다. 좌석은 공연장 배치와 같고 모두 AVAILABLE, 작품·가격은 공연 주기 생성과 같다")
    void createsTodayTrialPerformance() throws Exception {
        long smallestVenue = jdbcTemplate.queryForObject("SELECT min(id) FROM venues", Long.class);
        String smallestVenueName = jdbcTemplate.queryForObject("SELECT name FROM venues WHERE id = ?", String.class, smallestVenue);

        String body = mockMvc.perform(post(PATH))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.startsAt").value("2026-12-01T14:59:00Z"))
                .andExpect(jsonPath("$.venue").value(smallestVenueName))
                .andExpect(jsonPath("$.length()").value(6))
                .andReturn().getResponse().getContentAsString();

        long id = ((Number) JsonPath.read(body, "$.id")).longValue();
        assertThat(jdbcTemplate.queryForObject("SELECT venue_id FROM performances WHERE id = ?", Long.class, id)).isEqualTo(smallestVenue);
        assertThat(jdbcTemplate.queryForList("SELECT DISTINCT status FROM seats WHERE performance_id = ?", String.class, id)).containsExactly("AVAILABLE");
        assertThat(jdbcTemplate.queryForList("""
                SELECT seat_row || seat_number || ':' || grid_row || ',' || grid_column FROM seats WHERE performance_id = ? ORDER BY 1""", String.class, id))
                .isEqualTo(jdbcTemplate.queryForList("""
                        SELECT seat_row || seat_number || ':' || grid_row || ',' || grid_column FROM venue_seats WHERE venue_id = ? ORDER BY 1""",
                        String.class, smallestVenue));
        // 공연 주기 생성이 만든 회차 가운데 같은 작품·가격의 회차가 있다.
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM performances p JOIN performances t ON t.id = ?
                WHERE p.id <> t.id AND p.work_id = t.work_id AND p.price = t.price AND p.starts_at > ?""", Integer.class,
                id, java.sql.Timestamp.from(clock.instant()))).isPositive();
        mockMvc.perform(post(PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.price").value(
                jdbcTemplate.queryForObject("SELECT price FROM performances WHERE id = ?", Integer.class, id)));
    }

    @Test
    @DisplayName("다시 부르면 같은 회차를 주고 회차·좌석이 늘지 않는다")
    void secondCallReturnsSamePerformance() throws Exception {
        Object first = JsonPath.read(mockMvc.perform(post(PATH)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");
        Integer performances = jdbcTemplate.queryForObject("SELECT count(*) FROM performances", Integer.class);
        Integer seats = jdbcTemplate.queryForObject("SELECT count(*) FROM seats", Integer.class);

        mockMvc.perform(post(PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.id").value(first));

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM performances", Integer.class)).isEqualTo(performances);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM seats", Integer.class)).isEqualTo(seats);
    }

    @Test
    @DisplayName("한국 날짜가 UTC 날짜와 다른 시각(한국 12월 2일 0시 5분 = UTC 12월 1일 15:05)에는 한국 날짜(12월 2일) 23:59 회차를 만든다")
    void usesKoreanDate() throws Exception {
        clock.setInstant(Instant.parse("2026-12-01T15:05:00Z"));
        mockMvc.perform(post(PATH)).andExpect(status().isOk()).andExpect(jsonPath("$.startsAt").value("2026-12-02T14:59:00Z"));
    }

    @Test
    @DisplayName("초기화(시드 + 공연 주기 생성)는 시험 회차를 만들지 않는다(오늘 회차가 없다)")
    void resetDoesNotCreateTrial() throws Exception {
        mockMvc.perform(post("/api/test-support/reset")).andExpect(status().isNoContent());
        List<Instant> today = jdbcTemplate.queryForList(
                "SELECT starts_at FROM performances WHERE starts_at >= ? AND starts_at < ?", java.sql.Timestamp.class,
                java.sql.Timestamp.from(Instant.parse("2026-11-30T15:00:00Z")), java.sql.Timestamp.from(Instant.parse("2026-12-01T15:00:00Z")))
                .stream().map(java.sql.Timestamp::toInstant).toList();
        assertThat(today).doesNotContain(Instant.parse("2026-12-01T14:59:00Z"));
    }
}
