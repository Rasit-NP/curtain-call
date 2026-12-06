package com.curtaincall.support;

import java.sql.Timestamp;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 통합 테스트가 직원(staff_members, staff_venues)을 SQL로 직접 만들고, 입장 코드·입장 기록·지난 입장 코드를 SQL로 본다(R14·R15, spec 2.1·3.4).
 * 직원을 만드는 API는 없다(마이그레이션으로만 넣는다).
 */
public class TestStaff {

    private final JdbcTemplate jdbcTemplate;
    private final TestUsers testUsers;

    public TestStaff(JdbcTemplate jdbcTemplate, TestUsers testUsers) {
        this.jdbcTemplate = jdbcTemplate;
        this.testUsers = testUsers;
    }

    /** 모든 공연장을 맡은 직원을 만들고 사용자 id를 돌려준다. */
    public long createAllVenues(String username, String nickname) {
        long userId = testUsers.create(username, username + "-password", nickname);
        jdbcTemplate.update("INSERT INTO staff_members (user_id, all_venues) VALUES (?, true)", userId);
        return userId;
    }

    /** 공연장 venueIds만 맡은 직원을 만들고 사용자 id를 돌려준다. */
    public long createForVenues(String username, String nickname, long... venueIds) {
        long userId = testUsers.create(username, username + "-password", nickname);
        makeStaff(userId, false);
        for (long venueId : venueIds) {
            jdbcTemplate.update("INSERT INTO staff_venues (user_id, venue_id) VALUES (?, ?)", userId, venueId);
        }
        return userId;
    }

    /** 이미 있는 사용자를 직원으로 만든다. */
    public void makeStaff(long userId, boolean allVenues) {
        jdbcTemplate.update("INSERT INTO staff_members (user_id, all_venues) VALUES (?, ?)", userId, allVenues);
    }

    /** 직원 행(과 맡은 공연장)을 지운다. 사용자는 그대로다. */
    public void removeStaff(long userId) {
        jdbcTemplate.update("DELETE FROM staff_venues WHERE user_id = ?", userId);
        jdbcTemplate.update("DELETE FROM staff_members WHERE user_id = ?", userId);
    }

    /** 예매의 지금 입장 코드. */
    public String entryCode(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT entry_code FROM reservations WHERE id = ?", String.class, reservationId);
    }

    /** 모든 예매의 입장 코드(예매 id 오름차순, 취소한 예매 포함). */
    public List<String> entryCodes() {
        return jdbcTemplate.queryForList("SELECT entry_code FROM reservations ORDER BY id", String.class);
    }

    /** 지난 입장 코드 행(entry_code, reservation_id, retired_at)을 바꾼 순서(retired_at, entry_code)로. */
    public List<Map<String, Object>> retiredEntryCodes() {
        return jdbcTemplate.queryForList("SELECT entry_code, reservation_id, retired_at FROM retired_entry_codes ORDER BY retired_at, entry_code");
    }

    /** 예매의 입장 시각. 입장하지 않았으면 null. */
    public @Nullable Timestamp checkedInAt(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT checked_in_at FROM reservations WHERE id = ?", Timestamp.class, reservationId);
    }

    /** 예매를 입장 처리한 직원. 입장하지 않았으면 null. */
    public @Nullable Long checkedInBy(long reservationId) {
        return jdbcTemplate.queryForObject("SELECT checked_in_by_user_id FROM reservations WHERE id = ?", Long.class, reservationId);
    }

    /** 입장한 예매의 수. */
    public int countCheckedIn() {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM reservations WHERE checked_in_at IS NOT NULL", Integer.class);
        return count == null ? 0 : count;
    }
}
