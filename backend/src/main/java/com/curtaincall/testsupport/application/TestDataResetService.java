package com.curtaincall.testsupport.application;

import java.util.List;
import java.util.stream.Collectors;

import javax.sql.DataSource;

import org.flywaydb.core.Flyway;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.performance.application.PerformanceGenerator;
import com.curtaincall.queue.domain.QueueStore;
import com.curtaincall.testsupport.infra.SeedScripts;

/**
 * E2E 데이터 초기화(spec 6.9). e2e 프로필에서만 등록한다. 데이터를 비우고 시드를 다시 넣는다.
 *
 * <ul>
 *   <li>Flyway 이력 테이블을 뺀 모든 테이블을 {@code TRUNCATE ... RESTART IDENTITY CASCADE}로 비운다. 선점·예매·결제·멱등 기록뿐 아니라
 *       시드가 넣는 계정·공연장·공연·좌석도 비워, 바뀐 시드 값과 더해진 행이 남지 않게 한다. 테이블 목록은 DB에서 읽어 새 테이블도 빠지지 않는다.</li>
 *   <li>시드 파일을 버전 순서대로 다시 실행한다({@link SeedScripts}). Flyway 이력은 그대로 둔다(시드는 이미 적용된 것으로 남는다).</li>
 *   <li>그 뒤 앞으로의 공연을 만든다({@link PerformanceGenerator}, 결정 0235). 시드 파일의 공연은 일시가 고정돼 날짜가 지나면 시작한 공연(R7)이 되므로,
 *       local·e2e의 시드는 시드 파일과 공연 주기 생성을 합친 것이다. 서버가 뜰 때 만든 것과 같은 공연이 생긴다.</li>
 *   <li>한 트랜잭션에서 한다. TRUNCATE가 테이블을 배타적으로 잠그므로 다른 요청은 비운 상태를 보지 못하고 초기화가 끝나기를 기다린다.
 *       시드가 실패하면 비운 것도 되돌려진다.</li>
 * </ul>
 *
 * <ul>
 *   <li>Redis의 대기열 키(모든 공연의 줄과 입장)도 지운다(spec 6.9, 결정 0611의 12번). 이전 테스트의 입장이 다음 테스트에 남지 않게 한다.
 *       DB와 한 트랜잭션이 아니므로 DB를 비우는 일과 같은 요청 안에서 차례로 한다. 대기열이 응답하지 않으면 초기화는 실패한다(되돌려진다).</li>
 * </ul>
 *
 * <p>마이그레이션이 넣는 기준 데이터(시드가 아닌 데이터)가 생기면 비우는 범위를 다시 정한다(결정 0160).
 */
@Profile("e2e")
@Service
public class TestDataResetService {

    private final JdbcTemplate jdbcTemplate;
    private final DataSource dataSource;
    private final String flywayHistoryTable;
    private final PerformanceGenerator performanceGenerator;
    private final QueueStore queueStore;

    public TestDataResetService(JdbcTemplate jdbcTemplate, DataSource dataSource, Flyway flyway, PerformanceGenerator performanceGenerator,
            QueueStore queueStore) {
        this.jdbcTemplate = jdbcTemplate;
        this.dataSource = dataSource;
        this.performanceGenerator = performanceGenerator;
        this.queueStore = queueStore;
        this.flywayHistoryTable = flyway.getConfiguration().getTable();
    }

    @Transactional
    public void reset() {
        truncateAllTablesExceptFlywayHistory();
        SeedScripts.apply(dataSource);
        performanceGenerator.generateUpcoming();
        queueStore.clear();
    }

    private void truncateAllTablesExceptFlywayHistory() {
        List<String> tables = jdbcTemplate.queryForList(
                "SELECT tablename FROM pg_tables WHERE schemaname = current_schema() AND tablename <> ? ORDER BY tablename",
                String.class, flywayHistoryTable);
        if (tables.isEmpty()) {
            return;
        }
        String names = tables.stream()
                .map(name -> '"' + name.replace("\"", "\"\"") + '"')
                .collect(Collectors.joining(", "));
        jdbcTemplate.execute("TRUNCATE TABLE " + names + " RESTART IDENTITY CASCADE");
    }
}
