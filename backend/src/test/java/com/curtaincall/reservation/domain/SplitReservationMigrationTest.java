package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.sql.Timestamp;
import java.time.Instant;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import com.curtaincall.support.FreshDatabases;

/**
 * V14(나눠 선물, Issue #166, 결정 0661·0671). 배포 서버의 DB는 초기화하지 않으므로(결정 0211), V13까지의 스키마에 이미 있는 예매에도
 * 예매의 결제(payment_id)가 결제의 reservation_id로 채워지는지, 새 제약이 나뉜 예매만 같은 선점을 가리키게 하는지 SQL로 확인한다.
 * 직전 판 백엔드(되돌리기)가 넣는 모양(새 열 없음)의 예매도 계속 들어가는지 본다.
 */
@Tag("integration")
class SplitReservationMigrationTest {

    private static final Instant AT = Instant.parse("2026-12-01T10:00:00Z");

    @Test
    @DisplayName("V13의 예매(취소한 예매 포함)·결제가 있는 DB에 V14를 적용하면 예매의 결제가 채워지고, 직전 판처럼 새 열 없이 넣는 예매도 들어간다")
    void existingReservationsGetTheirPayment() {
        FreshDatabases.Database database = FreshDatabases.create("v14_existing");
        flyway(database, "13").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(database.jdbcUrl(), database.username(), database.password()));
        long user = id(jdbc, "INSERT INTO users (username, password_hash, nickname) VALUES ('v14', '{noop}x', 'v14') RETURNING id");
        long performance = performance(jdbc);
        long hold = hold(jdbc, user, performance);
        long reservation = reservation(jdbc, user, performance, hold, "2026-1201-0000-0001");
        long payment = id(jdbc, "INSERT INTO payments (user_id, hold_id, amount, status, reservation_id, created_at) VALUES (?, ?, 30000, 'SUCCEEDED', ?, ?) RETURNING id",
                user, hold, reservation, Timestamp.from(AT));

        long canceledHold = hold(jdbc, user, performance);
        long canceled = reservation(jdbc, user, performance, canceledHold, "2026-1201-0000-0003");
        jdbc.update("UPDATE reservations SET status = 'CANCELED', canceled_at = ? WHERE id = ?", Timestamp.from(AT), canceled);
        long refunded = id(jdbc, "INSERT INTO payments (user_id, hold_id, amount, status, reservation_id, created_at) VALUES (?, ?, 30000, 'REFUNDED', ?, ?) RETURNING id",
                user, canceledHold, canceled, Timestamp.from(AT));

        flyway(database, "latest").migrate();

        assertThat(jdbc.queryForObject("SELECT payment_id FROM reservations WHERE id = ?", Long.class, reservation)).isEqualTo(payment);
        assertThat(jdbc.queryForObject("SELECT payment_id FROM reservations WHERE id = ?", Long.class, canceled)).as("취소한 예매").isEqualTo(refunded);
        assertThat(jdbc.queryForObject("SELECT split_from_reservation_id FROM reservations WHERE id = ?", Long.class, reservation)).isNull();
        assertThat(jdbc.queryForObject("SELECT cancel_declines FROM reservations WHERE id = ?", Integer.class, reservation)).isZero();
        assertThat(jdbc.queryForObject("SELECT partial_cancelable FROM payments WHERE id = ?", Boolean.class, payment)).isNull();

        // 직전 판 백엔드(V14를 모름)가 넣는 예매: 새 열을 쓰지 않는다.
        long laterHold = hold(jdbc, user, performance);
        assertThatCode(() -> reservation(jdbc, user, performance, laterHold, "2026-1201-0000-0002")).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("선점 하나에 원래 예매는 하나이고, 나뉜 예매(split_from이 있음)만 같은 선점을 가리킬 수 있다. 나뉜 예매는 보낸 사람과 결제가 있어야 하고 거절 횟수는 음수가 아니다")
    void splitConstraints() {
        FreshDatabases.Database database = FreshDatabases.create("v14_constraints");
        flyway(database, "latest").migrate();
        JdbcTemplate jdbc = new JdbcTemplate(new DriverManagerDataSource(database.jdbcUrl(), database.username(), database.password()));
        long sender = id(jdbc, "INSERT INTO users (username, password_hash, nickname) VALUES ('sender', '{noop}x', 'sender') RETURNING id");
        long recipient = id(jdbc, "INSERT INTO users (username, password_hash, nickname) VALUES ('recipient', '{noop}x', 'recipient') RETURNING id");
        long performance = performance(jdbc);
        long hold = hold(jdbc, sender, performance);
        long original = reservation(jdbc, sender, performance, hold, "2026-1201-0000-0001");
        long payment = id(jdbc, "INSERT INTO payments (user_id, hold_id, amount, status, reservation_id, created_at) VALUES (?, ?, 60000, 'SUCCEEDED', ?, ?) RETURNING id",
                sender, hold, original, Timestamp.from(AT));
        jdbc.update("UPDATE reservations SET payment_id = ? WHERE id = ?", payment, original);

        assertThatThrownBy(() -> reservation(jdbc, sender, performance, hold, "2026-1201-0000-0002"))
                .as("같은 선점의 두 번째 원래 예매").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> split(jdbc, recipient, performance, hold, "2026-1201-0000-0003", original, null, payment))
                .as("보낸 사람 없는 나뉜 예매").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> split(jdbc, recipient, performance, hold, "2026-1201-0000-0004", original, sender, null))
                .as("결제 없는 나뉜 예매").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> split(jdbc, recipient, performance, hold, "2026-1201-0000-0005", original + 1000, sender, payment))
                .as("없는 원래 예매").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET payment_id = ? WHERE id = ?", payment + 1000, original))
                .as("없는 결제").isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbc.update("UPDATE reservations SET cancel_declines = -1 WHERE id = ?", original))
                .isInstanceOf(DataIntegrityViolationException.class);

        long first = split(jdbc, recipient, performance, hold, "2026-1201-0000-0006", original, sender, payment);
        long second = split(jdbc, recipient, performance, hold, "2026-1201-0000-0007", original, sender, payment);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM reservations WHERE hold_id = ?", Integer.class, hold)).isEqualTo(3);
        assertThat(first).isNotEqualTo(second);
    }

    private static Flyway flyway(FreshDatabases.Database database, String target) {
        return Flyway.configure()
                .dataSource(database.jdbcUrl(), database.username(), database.password())
                .locations("classpath:db/migration")
                .target(target)
                .load();
    }

    private static long performance(JdbcTemplate jdbc) {
        long venue = id(jdbc, "INSERT INTO venues (name) VALUES ('V14홀') RETURNING id");
        long work = id(jdbc, "INSERT INTO works (title) VALUES ('V14 작품') RETURNING id");
        return id(jdbc, "INSERT INTO performances (work_id, venue_id, starts_at, price) VALUES (?, ?, ?, 30000) RETURNING id",
                work, venue, Timestamp.from(AT.plusSeconds(86400 * 19)));
    }

    private static long hold(JdbcTemplate jdbc, long user, long performance) {
        return id(jdbc, "INSERT INTO holds (user_id, performance_id, status, created_at, expires_at) VALUES (?, ?, 'PAID', ?, ?) RETURNING id",
                user, performance, Timestamp.from(AT), Timestamp.from(AT.plusSeconds(300)));
    }

    /** 직전 판 백엔드처럼 새 열 없이 원래 예매를 넣는다. */
    private static long reservation(JdbcTemplate jdbc, long user, long performance, long hold, String number) {
        return id(jdbc, """
                INSERT INTO reservations (user_id, performance_id, hold_id, amount, reserved_at, status, reservation_number)
                VALUES (?, ?, ?, 30000, ?, 'CONFIRMED', ?) RETURNING id""", user, performance, hold, Timestamp.from(AT), number);
    }

    private static long split(JdbcTemplate jdbc, long user, long performance, long hold, String number, long splitFrom, Long giftedBy, Long payment) {
        return id(jdbc, """
                INSERT INTO reservations (user_id, performance_id, hold_id, amount, reserved_at, status, reservation_number,
                                          split_from_reservation_id, gifted_by_user_id, gifted_at, payment_id)
                VALUES (?, ?, ?, 30000, ?, 'CONFIRMED', ?, ?, ?, ?, ?) RETURNING id""",
                user, performance, hold, Timestamp.from(AT), number, splitFrom, giftedBy, giftedBy == null ? null : Timestamp.from(AT), payment);
    }

    private static long id(JdbcTemplate jdbc, String sql, Object... args) {
        Long id = jdbc.queryForObject(sql, Long.class, args);
        if (id == null) {
            throw new IllegalStateException("id를 돌려받지 못했다: " + sql);
        }
        return id;
    }
}
