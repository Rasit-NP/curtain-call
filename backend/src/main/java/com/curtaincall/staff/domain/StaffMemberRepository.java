package com.curtaincall.staff.domain;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

/** 직원 표와 맡은 공연장 표를 읽는다(spec 3.4). 잠그지 않는다(바꾸는 API가 없다, 결정 0703의 3번). */
public interface StaffMemberRepository extends JpaRepository<StaffMember, Long> {

    /** 이 사용자가 직원인지(직원 표에 행이 있는지). 로그인 응답의 staff, 직원 권한(403), 선물의 받는 사람 판정이 쓴다. */
    default boolean isStaff(long userId) {
        return existsById(userId);
    }

    /** 이 사용자가 이 공연장을 맡은 직원인지: 모든 공연장을 맡거나 맡은 공연장 표에 그 공연장이 있다(spec 2.2 '직원'). 직원이 아니면 false. */
    @Query(value = """
            SELECT EXISTS (
                SELECT 1 FROM staff_members s
                WHERE s.user_id = :userId
                  AND (s.all_venues OR EXISTS (SELECT 1 FROM staff_venues v WHERE v.user_id = s.user_id AND v.venue_id = :venueId)))""",
            nativeQuery = true)
    boolean coversVenue(long userId, long venueId);

    /** 맡은 공연장 표의 공연장 id(모든 공연장을 맡는 직원은 이 표를 보지 않는다). */
    @Query(value = "SELECT venue_id FROM staff_venues WHERE user_id = :userId", nativeQuery = true)
    List<Long> findVenueIds(long userId);
}
