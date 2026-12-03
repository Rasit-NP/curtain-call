package com.curtaincall.support;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 통합 테스트가 작품·공연장·배치·공연·좌석을 직접 만든다(시드에 기대지 않는다).
 *
 * <p>JPA 엔티티를 거치지 않고 SQL로 넣는다. 그래서 API 테스트가 엔티티 매핑까지 함께 검증하고, 스키마 제약 테스트는
 * 제약 자체를 검증한다.
 */
public class TestPerformances {

    private final JdbcTemplate jdbcTemplate;

    public TestPerformances(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 공연장을 만들고 id를 돌려준다. */
    public long createVenue(String name) {
        return insert("INSERT INTO venues (name) VALUES (?) RETURNING id", name);
    }

    /** 공연장 배치에 좌석 하나를 더한다. gridRow·gridColumn은 배치 격자의 줄·칸(1부터)이다. */
    public long addVenueSeat(long venueId, String row, int number, int gridRow, int gridColumn) {
        return insert("""
                INSERT INTO venue_seats (venue_id, seat_row, seat_number, grid_row, grid_column)
                VALUES (?, ?, ?, ?, ?) RETURNING id""", venueId, row, number, gridRow, gridColumn);
    }

    /** 작품을 만들고 id를 돌려준다. 제목은 작품마다 다르다(유니크 제약). posterUrl은 같은 출처의 경로이거나 null이다. */
    public long createWork(String title, @Nullable String posterUrl) {
        return insert("INSERT INTO works (title, poster_url) VALUES (?, ?) RETURNING id", title, posterUrl);
    }

    /** 입장 인원(R12)이 admissionCapacity인 작품을 만들고 id를 돌려준다. */
    public long createWork(String title, @Nullable String posterUrl, int admissionCapacity) {
        return insert("INSERT INTO works (title, poster_url, admission_capacity) VALUES (?, ?, ?) RETURNING id", title, posterUrl,
                admissionCapacity);
    }

    /** 제목이 title인 작품(포스터 없음, 없으면 만든다)의 공연을 만들고 id를 돌려준다. 좌석은 {@link #addSeat}로 따로 더한다. */
    public long createPerformance(String title, long venueId, Instant startsAt, int price) {
        return createPerformance(title, venueId, startsAt, price, null);
    }

    /**
     * 제목이 title이고 포스터가 posterUrl(같은 출처의 경로, 예: /posters/small-room-hamlet.svg)인 작품의 공연을 만들고 id를 돌려준다.
     * 같은 제목의 작품이 있으면 그 작품을 쓰고, 없으면 만든다. 같은 제목인데 포스터가 다르면 테스트 준비가 잘못된 것이라 실패한다.
     */
    public long createPerformance(String title, long venueId, Instant startsAt, int price, @Nullable String posterUrl) {
        return createPerformanceOfWork(workFor(title, posterUrl), venueId, startsAt, price);
    }

    /** 작품 workId의 공연을 만들고 id를 돌려준다. */
    public long createPerformanceOfWork(long workId, long venueId, Instant startsAt, int price) {
        return insert("""
                INSERT INTO performances (work_id, venue_id, starts_at, price)
                VALUES (?, ?, ?, ?) RETURNING id""", workId, venueId, Timestamp.from(startsAt), price);
    }

    /** 공연 좌석 하나를 AVAILABLE로 더한다. */
    public long addSeat(long performanceId, String row, int number, int gridRow, int gridColumn) {
        return addSeat(performanceId, row, number, gridRow, gridColumn, "AVAILABLE");
    }

    /** 공연 좌석 하나를 정한 저장 상태로 더한다. */
    public long addSeat(long performanceId, String row, int number, int gridRow, int gridColumn, String status) {
        return insert("""
                INSERT INTO seats (performance_id, seat_row, seat_number, grid_row, grid_column, status)
                VALUES (?, ?, ?, ?, ?, ?) RETURNING id""", performanceId, row, number, gridRow, gridColumn, status);
    }

    /** 공연 행을 값은 그대로 두고 다시 쓴다(PostgreSQL은 새 행 버전을 만든다). 행의 물리적 저장 순서를 id 순서와 다르게 만들 때 쓴다. */
    public void rewritePerformance(long performanceId) {
        jdbcTemplate.update("UPDATE performances SET price = price WHERE id = ?", performanceId);
    }

    private long workFor(String title, @Nullable String posterUrl) {
        List<Map<String, Object>> existing = jdbcTemplate.queryForList("SELECT id, poster_url FROM works WHERE title = ?", title);
        if (existing.isEmpty()) {
            return createWork(title, posterUrl);
        }
        Map<String, Object> work = existing.getFirst();
        if (!Objects.equals(work.get("poster_url"), posterUrl)) {
            throw new IllegalStateException("같은 제목의 작품이 다른 포스터로 이미 있다: " + title + " " + work.get("poster_url"));
        }
        return ((Number) work.get("id")).longValue();
    }

    private long insert(String sql, Object... args) {
        Long id = jdbcTemplate.queryForObject(sql, Long.class, args);
        if (id == null) {
            throw new IllegalStateException("id를 돌려받지 못했다: " + sql);
        }
        return id;
    }
}
