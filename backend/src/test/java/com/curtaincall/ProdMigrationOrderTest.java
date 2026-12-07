package com.curtaincall;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.flywaydb.core.Flyway;
import org.jspecify.annotations.Nullable;
import org.flywaydb.core.api.output.MigrateResult;
import org.flywaydb.core.api.output.ValidateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.curtaincall.support.FreshDatabases;

/**
 * 배포 서버의 DB는 초기화하지 않고 배포마다 이어서 마이그레이션한다(Issue #71 '이미 정한 정책').
 * 시연 데이터가 들어간 운영 DB에 다음 스키마 마이그레이션(지금 가장 큰 버전 + 1)을 더해도 적용되는지, application.yml의 prod 설정 그대로 확인한다.
 *
 * <p>시연 데이터를 버전 마이그레이션(예: V1000__)으로 넣으면, 그 뒤에 더한 V6 같은 스키마 마이그레이션은 이미 적용된 가장 큰 버전보다 작아
 * out-of-order를 끈 prod에서 검증에 걸리고 애플리케이션이 뜨지 않는다(결정 0013에서 local로 재현한 것과 같은 실패).
 */
@Tag("integration")
class ProdMigrationOrderTest {

    private static final Pattern SCHEMA_MIGRATION = Pattern.compile("V(\\d+)__.+\\.sql");
    /** 버전 마이그레이션(시연 데이터의 V15.1처럼 점이 든 버전 포함). */
    private static final Pattern VERSIONED_MIGRATION = Pattern.compile("V([\\d.]+)__.+\\.sql");
    /**
     * 운영에 이미 배포된 시연 데이터의 반복 마이그레이션. 여기에 없는 반복 마이그레이션을 db/demo에 더하면, 그 배포가 실패해 직전 판으로 되돌릴 때
     * 직전 판이 'DB에 적용됐지만 자기에게 없는 반복 마이그레이션'으로 검증에 실패해 뜨지 못한다(결정 0713). 새 시연 데이터는 버전 마이그레이션으로 더한다.
     */
    private static final Set<String> RELEASED_DEMO_REPEATABLES = Set.of("R__demo_users.sql", "R__demo_venues.sql");
    private static final String PROBE_TABLE = "later_schema_change_probe";
    /** #83(닉네임·포스터) 전에 배포 서버에 적용된 마지막 스키마 마이그레이션. */
    private static final String BEFORE_ISSUE_83 = "6";
    /** #96(작품) 전에 배포 서버에 적용된 마지막 스키마 마이그레이션. */
    private static final String BEFORE_ISSUE_96 = "8";
    /** #104(예매 취소·예매번호) 전에 배포 서버에 적용된 마지막 스키마 마이그레이션. */
    private static final String BEFORE_ISSUE_104 = "9";
    /** #112(예매 선물) 전에 배포 서버에 적용된 마지막 스키마 마이그레이션. */
    private static final String BEFORE_ISSUE_112 = "10";

    @Test
    @DisplayName("시연 데이터가 들어간 운영 DB에도 나중에 더한 스키마 마이그레이션이 적용된다(prod는 out-of-order를 끈 채로)")
    void laterSchemaMigrationAppliesToProdDatabase(@TempDir Path laterMigrations) throws IOException {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);
        FreshDatabases.Database database = FreshDatabases.create("prod_later_migration");

        // 지금 배포: 빈 DB에 스키마와 시연 데이터가 들어간다.
        flyway(database, locations, outOfOrder).migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource(database));
        List<String> usersBefore = jdbc.queryForList("SELECT username FROM users ORDER BY username", String.class);
        assertThat(usersBefore).as("시연 계정").isNotEmpty();

        // 다음 배포: 스키마 마이그레이션 하나를 더한다.
        BigInteger next = latestSchemaMigrationVersion().add(BigInteger.ONE);
        Files.writeString(laterMigrations.resolve("V" + next + "__later_schema_change_probe.sql"),
                "CREATE TABLE " + PROBE_TABLE + " (id INTEGER);\n");
        List<String> withLater = new ArrayList<>(locations);
        withLater.add("filesystem:" + laterMigrations.toAbsolutePath());

        MigrateResult result = flyway(database, withLater, outOfOrder).migrate();

        assertThat(result.success).isTrue();
        assertThat(result.migrations).extracting(migration -> migration.version).containsExactly(next.toString());
        assertThat(jdbc.queryForObject("SELECT to_regclass(?)::text", String.class, PROBE_TABLE)).isEqualTo(PROBE_TABLE);
        assertThat(jdbc.queryForList("SELECT username FROM users ORDER BY username", String.class)).isEqualTo(usersBefore);
    }

    @Test
    @DisplayName("배포 서버에 이미 있는 시연 계정과 공연에도 닉네임과 포스터가 채워지고, 그 값은 빈 DB에 처음 배포할 때와 같다(Issue #83)")
    void existingDemoAccountsAndPerformancesGetNicknamesAndPosters() {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);

        // 지금 배포 서버: #83 전 스키마(V6까지)에 닉네임 없는 시연 계정과 포스터 없는 공연이 있다.
        FreshDatabases.Database existing = FreshDatabases.create("prod_existing_data");
        Flyway.configure()
                .dataSource(existing.jdbcUrl(), existing.username(), existing.password())
                .locations("classpath:db/migration")
                .target(BEFORE_ISSUE_83)
                .load()
                .migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource(existing));
        for (int i = 1; i <= 5; i++) {
            jdbc.update("INSERT INTO users (username, password_hash) VALUES (?, '{noop}demo1234')", "demo" + i);
        }
        long venue = jdbc.queryForObject("INSERT INTO venues (name) VALUES ('기존 공연장') RETURNING id", Long.class);
        insertPerformance(jdbc, "작은 방의 햄릿", venue, "2026-12-01T10:30:00Z");
        insertPerformance(jdbc, "다락방의 갈매기", venue, "2026-12-02T10:30:00Z");
        insertPerformance(jdbc, "포스터를 정하지 않은 작품", venue, "2026-12-03T10:30:00Z");

        // 다음 배포: 지금 코드의 마이그레이션과 시연 데이터를 prod 설정 그대로 적용한다.
        MigrateResult result = flyway(existing, locations, outOfOrder).migrate();

        assertThat(result.success).isTrue();
        Map<String, String> existingNicknames = nicknamesByUsername(jdbc);
        assertThat(existingNicknames).containsOnlyKeys("demo1", "demo2", "demo3", "demo4", "demo5", "staff.demo").doesNotContainValue(null);
        assertThat(jdbc.queryForList("SELECT title || ' ' || coalesce(poster_url, 'NULL') FROM performances ORDER BY starts_at", String.class))
                .containsExactly(
                        "작은 방의 햄릿 /posters/small-room-hamlet.svg",
                        "다락방의 갈매기 /posters/attic-seagull.svg",
                        "포스터를 정하지 않은 작품 NULL");

        // 빈 DB에 처음 배포하면 시연 계정은 반복 마이그레이션(R__demo_users.sql)이 넣는다. 두 길의 닉네임이 같아야 한다.
        FreshDatabases.Database fresh = FreshDatabases.create("prod_fresh_data");
        flyway(fresh, locations, outOfOrder).migrate();
        assertThat(nicknamesByUsername(new JdbcTemplate(dataSource(fresh)))).isEqualTo(existingNicknames);
    }

    /**
     * 배포 서버의 DB는 초기화하지 않는다(결정 0211). #96 전 스키마(V8까지)의 공연 행은 제목·포스터를 직접 가진다. 다음 배포에서 지금 코드의 마이그레이션을
     * prod 설정 그대로 적용하면, 이미 있는 회차가 같은 제목·포스터의 작품을 가리킨다. 제목이 같은 회차는 작품 하나에 모이고, 공연 행(id, 공연장, 시각, 가격)은 그대로다.
     */
    @Test
    @DisplayName("배포 서버에 이미 있는 회차는 같은 제목·포스터의 작품을 가리키게 옮겨지고, 제목이 같은 회차는 작품 하나에 모인다(Issue #96)")
    void existingPerformancesMoveToWorks() {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);

        // 지금 배포 서버: #96 전 스키마(V8까지). 공연 주기 생성이 만든 두 작품의 회차와, 포스터가 없거나 회차마다 다른 제목이 있다고 본다.
        FreshDatabases.Database existing = FreshDatabases.create("prod_existing_works");
        Flyway.configure()
                .dataSource(existing.jdbcUrl(), existing.username(), existing.password())
                .locations("classpath:db/migration")
                .target(BEFORE_ISSUE_96)
                .load()
                .migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource(existing));
        long hall = jdbc.queryForObject("INSERT INTO venues (name) VALUES ('기존 커튼홀') RETURNING id", Long.class);
        long attic = jdbc.queryForObject("INSERT INTO venues (name) VALUES ('기존 다락극장') RETURNING id", Long.class);
        insertPerformance(jdbc, "작은 방의 햄릿", hall, "2026-12-01T10:30:00Z", 30000, "/posters/small-room-hamlet.svg");
        insertPerformance(jdbc, "다락방의 갈매기", attic, "2026-12-01T10:30:00Z", 25000, "/posters/attic-seagull.svg");
        insertPerformance(jdbc, "작은 방의 햄릿", hall, "2026-12-02T10:30:00Z", 30000, "/posters/small-room-hamlet.svg");
        insertPerformance(jdbc, "다락방의 갈매기", attic, "2026-12-02T10:30:00Z", 25000, "/posters/attic-seagull.svg");
        insertPerformance(jdbc, "포스터를 정하지 않은 작품", hall, "2026-12-03T10:30:00Z", 10000, null);
        // 같은 제목인데 앞 회차에는 포스터가 없고 뒤 회차에는 있다: 작품은 포스터가 있는 가장 최근 회차의 포스터를 갖는다.
        insertPerformance(jdbc, "포스터가 나중에 생긴 작품", attic, "2026-12-03T10:30:00Z", 20000, null);
        insertPerformance(jdbc, "포스터가 나중에 생긴 작품", attic, "2026-12-04T10:30:00Z", 20000, "/posters/later.svg");
        List<Map<String, Object>> performancesBefore = jdbc.queryForList(
                "SELECT id, venue_id, starts_at, price FROM performances ORDER BY id");

        // 다음 배포: 지금 코드의 마이그레이션과 시연 데이터를 prod 설정 그대로 적용한다.
        MigrateResult result = flyway(existing, locations, outOfOrder).migrate();

        assertThat(result.success).isTrue();
        // 작품은 제목마다 하나이고, 작품 id는 그 제목의 첫 회차(id) 순서다.
        assertThat(jdbc.queryForList("SELECT title || ' ' || coalesce(poster_url, 'NULL') FROM works ORDER BY id", String.class))
                .containsExactly(
                        "작은 방의 햄릿 /posters/small-room-hamlet.svg",
                        "다락방의 갈매기 /posters/attic-seagull.svg",
                        "포스터를 정하지 않은 작품 NULL",
                        "포스터가 나중에 생긴 작품 /posters/later.svg");
        assertThat(jdbc.queryForList("""
                SELECT p.id || ' ' || w.title FROM performances p JOIN works w ON w.id = p.work_id ORDER BY p.id""", String.class))
                .containsExactly(
                        performancesBefore.get(0).get("id") + " 작은 방의 햄릿",
                        performancesBefore.get(1).get("id") + " 다락방의 갈매기",
                        performancesBefore.get(2).get("id") + " 작은 방의 햄릿",
                        performancesBefore.get(3).get("id") + " 다락방의 갈매기",
                        performancesBefore.get(4).get("id") + " 포스터를 정하지 않은 작품",
                        performancesBefore.get(5).get("id") + " 포스터가 나중에 생긴 작품",
                        performancesBefore.get(6).get("id") + " 포스터가 나중에 생긴 작품");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM performances WHERE work_id IS NULL", Integer.class)).isZero();
        assertThat(jdbc.queryForList("SELECT id, venue_id, starts_at, price FROM performances ORDER BY id")).isEqualTo(performancesBefore);
    }

    /**
     * 배포가 상태 확인에 실패하면 직전 판으로 되돌린다(결정 0241). 직전 판은 지금 판이 적용한 마이그레이션 일부를 모른다. 모르는 버전 마이그레이션은 미래 버전이라 무시되지만
     * (Flyway의 *:future), 모르는 반복 마이그레이션은 검증 실패라 직전 판이 뜨지 못한다(결정 0713). 직전 판을 '가장 큰 스키마 버전과 그 뒤 버전의 마이그레이션,
     * 운영에 배포되지 않은 반복 마이그레이션이 없는 판'으로 흉내 내, 지금 판이 마이그레이션한 운영 DB에서 직전 판의 Flyway가 prod 설정 그대로 지나는지 본다.
     */
    @Test
    @DisplayName("되돌린 직전 판(가장 큰 스키마 마이그레이션과 그 뒤의 시연 데이터를 모름)도 지금 판이 마이그레이션한 운영 DB에서 마이그레이션 검증을 지나 뜬다")
    void previousReleaseStartsOnMigratedProdDatabase(@TempDir Path previous) throws IOException {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);
        FreshDatabases.Database database = FreshDatabases.create("prod_rollback");
        assertThat(flyway(database, locations, outOfOrder).migrate().success).isTrue();

        BigDecimal latest = new BigDecimal(latestSchemaMigrationVersion());
        List<String> previousLocations = new ArrayList<>();
        for (String location : locations) {
            String folder = location.substring(location.indexOf(':') + 1);
            Path copy = Files.createDirectories(previous.resolve(folder));
            for (Resource script : new PathMatchingResourcePatternResolver().getResources(location + "/*.sql")) {
                String name = script.getFilename();
                Matcher versioned = VERSIONED_MIGRATION.matcher(name);
                boolean known = versioned.matches()
                        ? new BigDecimal(versioned.group(1)).compareTo(latest) < 0
                        : RELEASED_DEMO_REPEATABLES.contains(name) || !folder.endsWith("demo");
                if (known) {
                    try (InputStream in = script.getInputStream()) {
                        Files.copy(in, copy.resolve(name));
                    }
                }
            }
            previousLocations.add("filesystem:" + copy.toAbsolutePath());
        }

        ValidateResult validated = flyway(database, previousLocations, outOfOrder).validateWithResult();

        assertThat(validated.invalidMigrations).extracting(invalid -> invalid.description + ": " + invalid.errorDetails.errorMessage).isEmpty();
        assertThat(flyway(database, previousLocations, outOfOrder).migrate().migrationsExecuted).isZero();
    }

    @Test
    @DisplayName("시연 데이터(db/demo)의 반복 마이그레이션은 운영에 이미 배포된 것뿐이다(새 시연 데이터는 버전 마이그레이션으로 더해 되돌린 직전 판이 뜨게 한다)")
    void demoDataAddsNoNewRepeatableMigrations() throws IOException {
        List<String> repeatables = Arrays.stream(new PathMatchingResourcePatternResolver().getResources("classpath:db/demo/*.sql"))
                .map(Resource::getFilename)
                .filter(name -> name.startsWith("R__"))
                .toList();

        assertThat(RELEASED_DEMO_REPEATABLES).containsAll(repeatables);
    }

    /**
     * 배포 서버의 DB는 초기화하지 않는다(결정 0211). #104 전 스키마(V9까지)의 예매에는 예매번호·상태가 없다. 다음 배포에서 지금 코드의 마이그레이션을
     * prod 설정 그대로 적용하면, 이미 있는 예매는 취소하지 않은 예매(CONFIRMED)가 되고 같은 형식의 서로 다른 예매번호를 받는다(앞 8자리는 예매한 한국 날짜).
     * 예매·좌석·결제의 다른 값은 그대로다.
     */
    @Test
    @DisplayName("배포 서버에 이미 있는 예매에도 같은 형식의 서로 다른 예매번호가 채워지고(앞 8자리는 예매한 한국 날짜), 취소하지 않은 예매가 된다(Issue #104)")
    void existingReservationsGetReservationNumbers() {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);

        // 지금 배포 서버: #104 전 스키마(V9까지). 한국 날짜가 바뀌는 15:00Z 앞뒤와 같은 날의 예매가 있다고 본다.
        FreshDatabases.Database existing = FreshDatabases.create("prod_existing_reservations");
        Flyway.configure()
                .dataSource(existing.jdbcUrl(), existing.username(), existing.password())
                .locations("classpath:db/migration")
                .target(BEFORE_ISSUE_104)
                .load()
                .migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource(existing));
        long user = jdbc.queryForObject("""
                INSERT INTO users (username, password_hash, nickname) VALUES ('demo1', '{noop}demo1234', '시연관객1') RETURNING id""", Long.class);
        long venue = jdbc.queryForObject("INSERT INTO venues (name) VALUES ('기존 커튼홀') RETURNING id", Long.class);
        long work = jdbc.queryForObject("INSERT INTO works (title) VALUES ('작은 방의 햄릿') RETURNING id", Long.class);
        long performance = jdbc.queryForObject("""
                INSERT INTO performances (work_id, venue_id, starts_at, price) VALUES (?, ?, '2026-12-20T10:00:00Z', 30000) RETURNING id""",
                Long.class, work, venue);
        String[] reservedAts = {"2026-12-01T14:59:59Z", "2026-12-01T15:00:00Z", "2026-12-01T15:00:00Z", "2026-12-31T15:00:00Z"};
        for (int i = 0; i < reservedAts.length; i++) {
            long seat = jdbc.queryForObject("""
                    INSERT INTO seats (performance_id, seat_row, seat_number, grid_row, grid_column, status)
                    VALUES (?, 'A', ?, 1, ?, 'SOLD') RETURNING id""", Long.class, performance, i + 1, i + 1);
            long hold = jdbc.queryForObject("""
                    INSERT INTO holds (user_id, performance_id, status, created_at, expires_at)
                    VALUES (?, ?, 'PAID', ?::timestamptz, ?::timestamptz + interval '5 minutes') RETURNING id""",
                    Long.class, user, performance, reservedAts[i], reservedAts[i]);
            long reservation = jdbc.queryForObject("""
                    INSERT INTO reservations (user_id, performance_id, hold_id, amount, reserved_at)
                    VALUES (?, ?, ?, 30000, ?::timestamptz) RETURNING id""", Long.class, user, performance, hold, reservedAts[i]);
            jdbc.update("INSERT INTO reservation_seats (reservation_id, seat_id) VALUES (?, ?)", reservation, seat);
            jdbc.update("""
                    INSERT INTO payments (user_id, hold_id, amount, status, reservation_id, created_at)
                    VALUES (?, ?, 30000, 'SUCCEEDED', ?, ?::timestamptz)""", user, hold, reservation, reservedAts[i]);
        }
        List<Map<String, Object>> reservationsBefore = jdbc.queryForList(
                "SELECT id, user_id, performance_id, hold_id, amount, reserved_at FROM reservations ORDER BY id");
        List<Map<String, Object>> seatsBefore = jdbc.queryForList("SELECT reservation_id, seat_id FROM reservation_seats ORDER BY reservation_id");

        // 다음 배포: 지금 코드의 마이그레이션과 시연 데이터를 prod 설정 그대로 적용한다.
        MigrateResult result = flyway(existing, locations, outOfOrder).migrate();

        assertThat(result.success).isTrue();
        List<String> numbers = jdbc.queryForList("SELECT reservation_number FROM reservations ORDER BY id", String.class);
        assertThat(numbers).hasSize(4).doesNotHaveDuplicates();
        assertThat(numbers.get(0)).matches("2026-1201-\\d{4}-\\d{4}");
        assertThat(numbers.get(1)).matches("2026-1202-\\d{4}-\\d{4}");
        assertThat(numbers.get(2)).matches("2026-1202-\\d{4}-\\d{4}");
        assertThat(numbers.get(3)).matches("2027-0101-\\d{4}-\\d{4}");
        assertThat(jdbc.queryForList("SELECT status || ' ' || coalesce(canceled_at::text, 'NULL') FROM reservations ORDER BY id", String.class))
                .containsOnly("CONFIRMED NULL");
        assertThat(jdbc.queryForList("SELECT id, user_id, performance_id, hold_id, amount, reserved_at FROM reservations ORDER BY id"))
                .isEqualTo(reservationsBefore);
        assertThat(jdbc.queryForList("SELECT reservation_id, seat_id FROM reservation_seats ORDER BY reservation_id")).isEqualTo(seatsBefore);
        assertThat(jdbc.queryForList("SELECT DISTINCT status FROM payments", String.class)).containsExactly("SUCCEEDED");
    }

    /**
     * 배포 서버의 DB는 초기화하지 않는다(결정 0211). #112 전 스키마(V10까지)의 예매에는 보낸 사람·선물한 시각이 없다. 다음 배포에서 지금 코드의 마이그레이션을
     * prod 설정 그대로 적용하면, 이미 있는 예매(취소한 예매 포함)는 선물하지 않은 예매로 그대로이고 예매·좌석·결제의 다른 값도 그대로다.
     */
    @Test
    @DisplayName("배포 서버에 이미 있는 예매(취소한 예매 포함)는 선물하지 않은 예매로 그대로다(보낸 사람·선물한 시각 없음, 다른 값 그대로, Issue #112)")
    void existingReservationsStayNotGifted() {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);

        // 지금 배포 서버: #112 전 스키마(V10까지). 취소하지 않은 예매와 취소한 예매가 있다고 본다.
        FreshDatabases.Database existing = FreshDatabases.create("prod_existing_gifts");
        Flyway.configure()
                .dataSource(existing.jdbcUrl(), existing.username(), existing.password())
                .locations("classpath:db/migration")
                .target(BEFORE_ISSUE_112)
                .load()
                .migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource(existing));
        long user = jdbc.queryForObject("""
                INSERT INTO users (username, password_hash, nickname) VALUES ('demo1', '{noop}demo1234', '시연관객1') RETURNING id""", Long.class);
        long venue = jdbc.queryForObject("INSERT INTO venues (name) VALUES ('기존 커튼홀') RETURNING id", Long.class);
        long work = jdbc.queryForObject("INSERT INTO works (title) VALUES ('작은 방의 햄릿') RETURNING id", Long.class);
        long performance = jdbc.queryForObject("""
                INSERT INTO performances (work_id, venue_id, starts_at, price) VALUES (?, ?, '2026-12-20T10:00:00Z', 30000) RETURNING id""",
                Long.class, work, venue);
        String[][] reservations = {{"CONFIRMED", "SOLD", "SUCCEEDED", null}, {"CANCELED", "AVAILABLE", "REFUNDED", "2026-12-02T10:00:00Z"}};
        for (int i = 0; i < reservations.length; i++) {
            String[] r = reservations[i];
            long seat = jdbc.queryForObject("""
                    INSERT INTO seats (performance_id, seat_row, seat_number, grid_row, grid_column, status)
                    VALUES (?, 'A', ?, 1, ?, ?) RETURNING id""", Long.class, performance, i + 1, i + 1, r[1]);
            long hold = jdbc.queryForObject("""
                    INSERT INTO holds (user_id, performance_id, status, created_at, expires_at)
                    VALUES (?, ?, 'PAID', '2026-12-01T10:00:00Z', '2026-12-01T10:05:00Z') RETURNING id""", Long.class, user, performance);
            long reservation = jdbc.queryForObject("""
                    INSERT INTO reservations (user_id, performance_id, hold_id, amount, reserved_at, status, canceled_at, reservation_number)
                    VALUES (?, ?, ?, 30000, '2026-12-01T10:01:00Z', ?, ?::timestamptz, ?) RETURNING id""",
                    Long.class, user, performance, hold, r[0], r[3], "2026-1201-0000-000" + i);
            jdbc.update("INSERT INTO reservation_seats (reservation_id, seat_id, reservation_status) VALUES (?, ?, ?)", reservation, seat, r[0]);
            jdbc.update("""
                    INSERT INTO payments (user_id, hold_id, amount, status, reservation_id, created_at)
                    VALUES (?, ?, 30000, ?, ?, '2026-12-01T10:01:00Z')""", user, hold, r[2], reservation);
        }
        String reservationColumns = "id, user_id, performance_id, hold_id, amount, reserved_at, status, canceled_at, reservation_number";
        List<Map<String, Object>> reservationsBefore = jdbc.queryForList("SELECT " + reservationColumns + " FROM reservations ORDER BY id");
        List<Map<String, Object>> seatsBefore = jdbc.queryForList(
                "SELECT reservation_id, seat_id, reservation_status FROM reservation_seats ORDER BY reservation_id");
        List<Map<String, Object>> paymentsBefore = jdbc.queryForList("SELECT id, user_id, status, reservation_id FROM payments ORDER BY id");

        // 다음 배포: 지금 코드의 마이그레이션과 시연 데이터를 prod 설정 그대로 적용한다.
        MigrateResult result = flyway(existing, locations, outOfOrder).migrate();

        assertThat(result.success).isTrue();
        assertThat(jdbc.queryForList(
                "SELECT coalesce(gifted_by_user_id::text, 'NULL') || ' ' || coalesce(gifted_at::text, 'NULL') FROM reservations ORDER BY id", String.class))
                .containsExactly("NULL NULL", "NULL NULL");
        assertThat(jdbc.queryForList("SELECT " + reservationColumns + " FROM reservations ORDER BY id")).isEqualTo(reservationsBefore);
        assertThat(jdbc.queryForList("SELECT reservation_id, seat_id, reservation_status FROM reservation_seats ORDER BY reservation_id"))
                .isEqualTo(seatsBefore);
        assertThat(jdbc.queryForList("SELECT id, user_id, status, reservation_id FROM payments ORDER BY id")).isEqualTo(paymentsBefore);
    }

    private static void insertPerformance(JdbcTemplate jdbc, String title, long venueId, String startsAt, int price,
            @Nullable String posterUrl) {
        jdbc.update("INSERT INTO performances (title, venue_id, starts_at, price, poster_url) VALUES (?, ?, ?::timestamptz, ?, ?)",
                title, venueId, startsAt, price, posterUrl);
    }

    private static void insertPerformance(JdbcTemplate jdbc, String title, long venueId, String startsAt) {
        jdbc.update("INSERT INTO performances (title, venue_id, starts_at, price) VALUES (?, ?, ?::timestamptz, 30000)",
                title, venueId, startsAt);
    }

    /**
     * 운영 시연 데이터의 직원 계정(V15.1__demo_staff.sql, 결정 0702의 8번·0713). 아이디가 이미 있으면 넣지 않고(그 계정을 직원으로 둔다), 닉네임이 다른 계정과 겹치면
     * 마이그레이션이 실패해 배포가 되돌려진다(조용히 직원 없이 넘어가지 않게).
     */
    @Test
    @DisplayName("운영 시연 데이터의 직원 계정은 같은 아이디가 이미 있으면 그 계정을 그대로 두고 직원으로 넣으며, 같은 닉네임('입장 직원')의 다른 계정이 있으면 마이그레이션이 실패한다(#173)")
    void demoStaffAccountSkipsExistingUsernameAndFailsOnNicknameCollision() {
        StandardEnvironment prod = prodEnvironment();
        List<String> locations = Binder.get(prod).bind("spring.flyway.locations", Bindable.listOf(String.class)).get();
        boolean outOfOrder = prod.getProperty("spring.flyway.out-of-order", Boolean.class, false);

        FreshDatabases.Database existing = FreshDatabases.create("prod_staff_existing");
        Flyway.configure().dataSource(existing.jdbcUrl(), existing.username(), existing.password()).locations("classpath:db/migration").load().migrate();
        JdbcTemplate jdbc = new JdbcTemplate(dataSource(existing));
        jdbc.update("INSERT INTO users (username, password_hash, nickname) VALUES ('staff.demo', '{noop}other', '먼저 넣은 직원')");
        assertThat(flyway(existing, locations, outOfOrder).migrate().success).isTrue();
        assertThat(jdbc.queryForList("SELECT nickname || ' ' || password_hash FROM users WHERE username = 'staff.demo'", String.class))
                .containsExactly("먼저 넣은 직원 {noop}other");
        assertThat(jdbc.queryForList("SELECT u.username FROM staff_members s JOIN users u ON u.id = s.user_id WHERE s.all_venues", String.class))
                .containsExactly("staff.demo");

        FreshDatabases.Database collision = FreshDatabases.create("prod_staff_collision");
        Flyway.configure().dataSource(collision.jdbcUrl(), collision.username(), collision.password()).locations("classpath:db/migration").load().migrate();
        JdbcTemplate collisionJdbc = new JdbcTemplate(dataSource(collision));
        collisionJdbc.update("INSERT INTO users (username, password_hash, nickname) VALUES ('someone', '{noop}x', '입장 직원')");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> flyway(collision, locations, outOfOrder).migrate())
                .isInstanceOf(org.flywaydb.core.api.FlywayException.class);
        assertThat(collisionJdbc.queryForObject("SELECT count(*) FROM staff_members", Integer.class)).isZero();
        assertThat(collisionJdbc.queryForList("SELECT username FROM users WHERE username = 'staff.demo'", String.class)).isEmpty();
    }

    private static Map<String, String> nicknamesByUsername(JdbcTemplate jdbc) {
        Map<String, String> nicknames = new TreeMap<>();
        jdbc.query("SELECT username, nickname FROM users", row -> {
            nicknames.put(row.getString("username"), row.getString("nickname"));
        });
        return nicknames;
    }

    private static Flyway flyway(FreshDatabases.Database database, List<String> locations, boolean outOfOrder) {
        return Flyway.configure()
                .dataSource(database.jdbcUrl(), database.username(), database.password())
                .locations(locations.toArray(String[]::new))
                .outOfOrder(outOfOrder)
                .load();
    }

    private static DriverManagerDataSource dataSource(FreshDatabases.Database database) {
        return new DriverManagerDataSource(database.jdbcUrl(), database.username(), database.password());
    }

    /** {@code db/migration}의 스키마 마이그레이션 중 가장 큰 버전. */
    private static BigInteger latestSchemaMigrationVersion() throws IOException {
        Resource[] migrations = new PathMatchingResourcePatternResolver().getResources("classpath:db/migration/*.sql");
        return Arrays.stream(migrations)
                .map(Resource::getFilename)
                .map(SCHEMA_MIGRATION::matcher)
                .filter(Matcher::matches)
                .map(matcher -> new BigInteger(matcher.group(1)))
                .max(BigInteger::compareTo)
                .orElseThrow();
    }

    /** application.yml의 prod 설정. 기계의 환경변수·시스템 속성이 결과를 바꾸지 않게 둘 다 뺀다(ApplicationProfilesTest와 같은 방식). */
    private static StandardEnvironment prodEnvironment() {
        StandardEnvironment env = new StandardEnvironment();
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        env.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        env.getPropertySources().addLast(new MapPropertySource("fakeEnv", Map.of(
                "DB_URL", "unused", "DB_USERNAME", "unused", "DB_PASSWORD", "unused", "JWT_SECRET", "unused",
                "TOSS_CLIENT_KEY", "unused", "TOSS_SECRET_KEY", "unused")));
        ConfigDataEnvironmentPostProcessor.applyTo(env, null, null, List.of("prod"));
        return env;
    }
}
