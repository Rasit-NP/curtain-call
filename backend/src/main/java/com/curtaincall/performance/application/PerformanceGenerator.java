package com.curtaincall.performance.application;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.performance.domain.PerformanceSchedule;
import com.curtaincall.performance.domain.PerformanceSchedule.PlannedPerformance;

/**
 * 공연 주기 생성(Issue #73, 결정 0234). 배포 서버는 초기화하지 않으므로(결정 0211) 서버가 앞으로의 공연을 채운다.
 * 공연 등록(사람이 공연을 만드는 화면과 권한)이 아니다. 정해진 시연용 일정({@link PerformanceSchedule})을 DB에 채울 뿐이다(결정 0182).
 *
 * <ul>
 *   <li>공연장은 DB에서 읽는다(운영은 시연 데이터, local·e2e는 시드). 이름이나 id를 가정하지 않는다.</li>
 *   <li>공연은 작품의 제목·가격·포스터 경로와 함께 {@code INSERT ... ON CONFLICT (venue_id, starts_at) DO NOTHING}으로 넣는다.
 *       같은 공연장·시작 시각이 이미 있으면 건너뛰고, 그 공연(제목, 포스터, 좌석)은 건드리지 않는다. 그래서 다시 돌려도, 다른 실행과 겹쳐도 중복이 생기지 않는다(유니크 제약, V6).</li>
 *   <li>새로 넣은 공연에만 좌석을 만든다. 좌석은 그 공연장 배치를 복사하고 모두 AVAILABLE이다(spec 2.1, 결정 0048).</li>
 *   <li>한 트랜잭션이다. E2E 초기화가 부르면 초기화의 트랜잭션에 함께 들어간다.</li>
 *   <li>현재 시각은 주입한 시계로만 얻는다.</li>
 * </ul>
 */
@Service
public class PerformanceGenerator {

    private static final Logger log = LoggerFactory.getLogger(PerformanceGenerator.class);

    private final Clock clock;
    private final JdbcTemplate jdbcTemplate;

    public PerformanceGenerator(Clock clock, JdbcTemplate jdbcTemplate) {
        this.clock = clock;
        this.jdbcTemplate = jdbcTemplate;
    }

    /** 앞으로의 공연 중 없는 것을 만들고, 새로 만든 공연 수를 돌려준다. */
    @Transactional
    public int generateUpcoming() {
        List<Long> venueIds = jdbcTemplate.queryForList("SELECT id FROM venues ORDER BY id", Long.class);
        int created = 0;
        for (PlannedPerformance planned : PerformanceSchedule.plan(clock.instant(), venueIds)) {
            List<Long> inserted = jdbcTemplate.queryForList("""
                    INSERT INTO performances (title, venue_id, starts_at, price, poster_url) VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT (venue_id, starts_at) DO NOTHING
                    RETURNING id""",
                    Long.class, planned.title(), planned.venueId(), planned.startsAt().atOffset(ZoneOffset.UTC), planned.price(),
                    planned.posterUrl());
            for (long performanceId : inserted) {
                jdbcTemplate.update("""
                        INSERT INTO seats (performance_id, seat_row, seat_number, grid_row, grid_column, status)
                        SELECT ?, seat_row, seat_number, grid_row, grid_column, 'AVAILABLE'
                        FROM venue_seats WHERE venue_id = ?
                        ORDER BY seat_row, seat_number""", performanceId, planned.venueId());
                created++;
            }
        }
        log.info("공연 주기 생성: 공연장 {}곳, 새로 만든 공연 {}개", venueIds.size(), created);
        return created;
    }
}
