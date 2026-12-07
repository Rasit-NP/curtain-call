package com.curtaincall.checkin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.curtaincall.support.FreshDatabases;

/**
 * 입장 코드와 직원의 스키마(V15, Issue #175, R14·R15, spec 2.1, 결정 0702). 배포 서버의 DB는 초기화하지 않으므로(결정 0211) V14까지의 스키마에 이미 있는 예매도
 * 서로 다른 입장 코드를 받는지, 직전 판 백엔드(되돌리기, 결정 0241·0702의 7번)가 입장 코드 없이 넣는 예매도 기본값으로 받는지, 새 제약을 SQL로 확인한다.
 */
@Tag("integration")
class EntryCodeMigrationTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");
    private static final String CODE_PATTERN = "CC1-[0-9A-F]{32}";

    @Test
    @DisplayName("R14: V14의 예매(취소한 예매 포함)가 있는 DB에 V15를 적용하면 모든 예매가 서로 다른 입장 코드를 받고 입장 기록은 비어 있다. 직전 판처럼 입장 코드 없이 넣는 예매도 기본값으로 받는다")
    void existingReservationsGetDistinctEntryCodes() {
        FreshDatabases.Database database = FreshDatabases.create("v15_existing");
        flyway(database, "14").migrate();
        JdbcTemplate jdbc = jdbc(database);
        long user = user(jdbc, "v15");
        long performance = performance(jdbc);
        for (int i = 1; i <= 5; i++) {
            reservation(jdbc, user, performance, hold(jdbc, user, performance), "2026-1201-0000-000" + i);
        }
        jdbc.update("UPDATE reservations SET status = 'CANCELED', canceled_at = ? WHERE reservation_number = '2026-1201-0000-0002'", Timestamp.from(AT));

        flyway(database, "latest").migrate();

        List<String> codes = jdbc.queryForList("SELECT entry_code FROM reservations ORDER BY id", String.class);
        assertThat(codes).hasSize(5).doesNotHaveDuplicates().allSatisfy(code -> assertThat(code).matches(CODE_PATTERN));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE checked_in_at IS NOT NULL OR checked_in_by_user_id IS NOT NULL",
                Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM retired_entry_codes", Integer.class)).isZero();

        // 직전 판 백엔드(V15를 모름)가 넣는 예매: 입장 코드 열을 쓰지 않는다.
        long later = reservation(jdbc, user, performance, hold(jdbc, user, performance), "2026-1201-0000-0009");
        assertThat(jdbc.queryForObject("SELECT entry_code FROM reservations WHERE id = ?", String.class, later))
                .matches(CODE_PATTERN).isNotIn(codes);
    }

    @Test
    @DisplayName("입장 코드는 비지 않고 모든 예매에서 고유하며, 입장 시각과 처리한 직원은 함께 있거나 함께 없다. 지난 입장 코드·직원·맡은 공연장 표의 키와 참조가 있다")
    void constraints() {
        FreshDatabases.Database database = FreshDatabases.create("v15_constraints");
        flyway(database, "latest").migrate();
        JdbcTemplate jdbc = jdbc(database);
        long user = user(jdbc, "owner");
        long staff = user(jdbc, "staff");
        long performance = performance(jdbc);
        long first = reservation(jdbc, user, performance, hold(jdbc, user, performance), "2026-1201-0000-0001");
        long second = reservation(jdbc, user, performance, hold(jdbc, user, performance), "2026-1201-0000-0002");
        String firstCode = jdbc.queryForObject("SELECT entry_code FROM reservations WHERE id = ?", String.class, first);

        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET entry_code = ? WHERE id = ?", firstCode, second))
                .as("겹치는 입장 코드").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET entry_code = NULL WHERE id = ?", first))
                .as("빈 입장 코드").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET checked_in_at = ? WHERE id = ?", Timestamp.from(AT), first))
                .as("직원 없는 입장 시각").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET checked_in_by_user_id = ? WHERE id = ?", staff, first))
                .as("시각 없는 처리한 직원").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET checked_in_at = ?, checked_in_by_user_id = ? WHERE id = ?",
                Timestamp.from(AT), staff + 1000, first)).as("없는 사용자").isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("UPDATE reservations SET checked_in_at = ?, checked_in_by_user_id = ? WHERE id = ?", Timestamp.from(AT), staff, first);

        jdbc.update("INSERT INTO retired_entry_codes (entry_code, reservation_id, retired_at) VALUES ('CC1-OLD', ?, ?)", second, Timestamp.from(AT));
        assertThatThrownBy(() -> jdbc.update("INSERT INTO retired_entry_codes (entry_code, reservation_id, retired_at) VALUES ('CC1-OLD', ?, ?)",
                first, Timestamp.from(AT))).as("같은 지난 입장 코드").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO retired_entry_codes (entry_code, reservation_id, retired_at) VALUES ('CC1-X', ?, ?)",
                second + 1000, Timestamp.from(AT))).as("없는 예매").isInstanceOf(DataIntegrityViolationException.class);

        assertThatThrownBy(() -> jdbc.update("INSERT INTO staff_members (user_id) VALUES (?)", staff + 1000))
                .as("없는 사용자의 직원 행").isInstanceOf(DataIntegrityViolationException.class);
        jdbc.update("INSERT INTO staff_members (user_id) VALUES (?)", staff);
        assertThat(jdbc.queryForObject("SELECT all_venues FROM staff_members WHERE user_id = ?", Boolean.class, staff)).isFalse();
        long venue = jdbc.queryForObject("SELECT venue_id FROM performances WHERE id = ?", Long.class, performance);
        jdbc.update("INSERT INTO staff_venues (user_id, venue_id) VALUES (?, ?)", staff, venue);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO staff_venues (user_id, venue_id) VALUES (?, ?)", staff, venue))
                .as("같은 맡은 공연장").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO staff_venues (user_id, venue_id) VALUES (?, ?)", user, venue))
                .as("직원이 아닌 사용자의 맡은 공연장").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("INSERT INTO staff_venues (user_id, venue_id) VALUES (?, ?)", staff, venue + 1000))
                .as("없는 공연장").isInstanceOf(DataIntegrityViolationException.class);
    }

    private static Flyway flyway(FreshDatabases.Database database, String target) {
        return Flyway.configure()
                .dataSource(database.jdbcUrl(), database.username(), database.password())
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private static JdbcTemplate jdbc(FreshDatabases.Database database) {
        return new JdbcTemplate(new DriverManagerDataSource(database.jdbcUrl(), database.username(), database.password()));
    }

    private static long user(JdbcTemplate jdbc, String name) {
        return id(jdbc, "INSERT INTO users (username, password_hash, nickname) VALUES (?, '{noop}x', ?) RETURNING id", name, name);
    }

    private static long performance(JdbcTemplate jdbc) {
        long venue = id(jdbc, "INSERT INTO venues (name) VALUES ('V15홀') RETURNING id");
        long work = id(jdbc, "INSERT INTO works (title) VALUES ('V15 작품') RETURNING id");
        return id(jdbc, "INSERT INTO performances (work_id, venue_id, starts_at, price) VALUES (?, ?, ?, 30000) RETURNING id",
                work, venue, Timestamp.from(AT.plusSeconds(86400 * 19)));
    }

    private static long hold(JdbcTemplate jdbc, long user, long performance) {
        return id(jdbc, "INSERT INTO holds (user_id, performance_id, status, created_at, expires_at) VALUES (?, ?, 'PAID', ?, ?) RETURNING id",
                user, performance, Timestamp.from(AT), Timestamp.from(AT.plusSeconds(300)));
    }

    /** 직전 판 백엔드처럼 입장 코드·입장 기록 열 없이 예매를 넣는다. */
    private static long reservation(JdbcTemplate jdbc, long user, long performance, long hold, String number) {
        return id(jdbc, """
                INSERT INTO reservations (user_id, performance_id, hold_id, amount, reserved_at, status, reservation_number)
                VALUES (?, ?, ?, 30000, ?, 'CONFIRMED', ?) RETURNING id""", user, performance, hold, Timestamp.from(AT), number);
    }

    private static long id(JdbcTemplate jdbc, String sql, Object... args) {
        Long id = jdbc.queryForObject(sql, Long.class, args);
        if (id == null) {
            throw new IllegalStateException("id를 돌려받지 못했다: " + sql);
        }
        return id;
    }
}
