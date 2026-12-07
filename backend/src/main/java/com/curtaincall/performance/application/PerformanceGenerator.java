package com.curtaincall.performance.application;

import java.time.Clock;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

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
 *   <li>작품은 제목으로 찾고, 없으면 제목·포스터 경로로 만든다({@code INSERT ... ON CONFLICT (title) DO NOTHING} 뒤에 제목으로 읽는다, Issue #96).
 *       같은 제목의 작품이 이미 있으면(배포 서버에서 옮겨진 작품 등) 그 작품을 쓰고 건드리지 않는다. 다른 실행과 겹쳐도 작품이 둘 생기지 않는다(유니크 제약, V9).</li>
 *   <li>공연은 작품과 가격을 넣어 {@code INSERT ... ON CONFLICT (venue_id, starts_at) DO NOTHING}으로 넣는다.
 *       같은 공연장·시작 시각이 이미 있으면 건너뛰고, 그 공연(작품, 좌석)은 건드리지 않는다. 그래서 다시 돌려도, 다른 실행과 겹쳐도 중복이 생기지 않는다(유니크 제약, V6).</li>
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
        Map<String, Long> workIds = new HashMap<>();
        int created = 0;
        for (PlannedPerformance planned : PerformanceSchedule.plan(clock.instant(), venueIds)) {
            long workId = workIds.computeIfAbsent(planned.title(), title -> workIdOf(title, planned.posterUrl(), planned.admissionCapacity()));
            if (insertWithSeats(planned, workId).isPresent()) {
                created++;
            }
        }
        log.info("공연 주기 생성: 공연장 {}곳, 새로 만든 공연 {}개", venueIds.size(), created);
        return created;
    }

    /**
     * 입장 처리 시험 회차(e2e 프로필의 시험 장치, spec 6.9, {@link PerformanceSchedule#checkInTrial})를 만들고 그 id를 돌려준다. 같은 공연장·시작 시각의 회차가 이미 있으면
     * 만들지 않고 그 회차의 id를 돌려준다. 좌석은 공연 주기 생성처럼 그 공연장 배치를 복사하고 모두 AVAILABLE이다.
     */
    @Transactional
    public long ensureCheckInTrial() {
        List<Long> venueIds = jdbcTemplate.queryForList("SELECT id FROM venues ORDER BY id", Long.class);
        PlannedPerformance planned = PerformanceSchedule.checkInTrial(clock.instant(), venueIds);
        long workId = workIdOf(planned.title(), planned.posterUrl(), planned.admissionCapacity());
        Optional<Long> inserted = insertWithSeats(planned, workId);
        if (inserted.isPresent()) {
            return inserted.get();
        }
        Long existing = jdbcTemplate.queryForObject("SELECT id FROM performances WHERE venue_id = ? AND starts_at = ?", Long.class,
                planned.venueId(), planned.startsAt().atOffset(ZoneOffset.UTC));
        if (existing == null) {
            throw new IllegalStateException("시험 회차를 찾지 못했다");
        }
        return existing;
    }

    /**
     * 공연 하나를 넣고 좌석을 그 공연장 배치에서 복사한다. 같은 공연장·시작 시각이 이미 있으면 아무것도 하지 않고 빈 값이다({@code ON CONFLICT DO NOTHING}).
     */
    private Optional<Long> insertWithSeats(PlannedPerformance planned, long workId) {
        List<Long> inserted = jdbcTemplate.queryForList("""
                INSERT INTO performances (work_id, venue_id, starts_at, price) VALUES (?, ?, ?, ?)
                ON CONFLICT (venue_id, starts_at) DO NOTHING
                RETURNING id""",
                Long.class, workId, planned.venueId(), planned.startsAt().atOffset(ZoneOffset.UTC), planned.price());
        for (long performanceId : inserted) {
            jdbcTemplate.update("""
                    INSERT INTO seats (performance_id, seat_row, seat_number, grid_row, grid_column, status)
                    SELECT ?, seat_row, seat_number, grid_row, grid_column, 'AVAILABLE'
                    FROM venue_seats WHERE venue_id = ?
                    ORDER BY seat_row, seat_number""", performanceId, planned.venueId());
        }
        return inserted.stream().findFirst();
    }

    /**
     * 제목이 title인 작품의 id. 없으면 포스터 경로·입장 인원(R12)과 함께 만든다. 이미 있는 작품의 포스터·입장 인원은 바꾸지 않는다. 넣기와 읽기를 한 문장(CTE)으로 하지 않는다: 같은 제목을 넣는 다른 실행이 먼저 커밋하면
     * 이 문장은 그 행을 기다렸다가 넣지 않는데, 같은 문장 안의 읽기는 시작할 때의 스냅샷이라 그 행을 보지 못한다. 다음 문장의 읽기는 커밋된 행을 본다.
     */
    private long workIdOf(String title, String posterUrl, int admissionCapacity) {
        jdbcTemplate.update("INSERT INTO works (title, poster_url, admission_capacity) VALUES (?, ?, ?) ON CONFLICT (title) DO NOTHING",
                title, posterUrl, admissionCapacity);
        Long id = jdbcTemplate.queryForObject("SELECT id FROM works WHERE title = ?", Long.class, title);
        if (id == null) {
            throw new IllegalStateException("작품을 찾지 못했다: " + title);
        }
        return id;
    }
}
