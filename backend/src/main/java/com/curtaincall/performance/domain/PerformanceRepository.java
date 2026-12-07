package com.curtaincall.performance.domain;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface PerformanceRepository extends JpaRepository<Performance, Long> {

    /**
     * 공연 목록(spec 6.2)과 작품별 공연 목록(spec 6.12): 시작하지 않은 공연(R7, {@code startsAt > now})만 시작 시각 오름차순, 같으면 id 오름차순.
     * 응답에 공연장 이름과 작품의 제목·포스터가 필요해 공연장과 작품을 함께 읽는다. 경계는 {@link Performance#hasStartedAt}의 반대다(시작 시각과 같으면 시작한 공연).
     *
     * <p>지난 공연은 지우지 않고 쌓이므로(공연 주기 생성) 자바가 아니라 쿼리에서 거른다.
     */
    @Query("select p from Performance p join fetch p.venue join fetch p.work where p.startsAt > :now order by p.startsAt asc, p.id asc")
    List<Performance> findUpcomingWithVenueAndWork(Instant now);

    /** 공연 하나를 공연장·작품과 함께 읽는다(공연 상세, 선점, 결제). */
    @Query("select p from Performance p join fetch p.venue join fetch p.work where p.id = :id")
    Optional<Performance> findWithVenueAndWorkById(long id);

    /** 여러 공연을 공연장·작품과 함께 읽는다(내 예매, spec 6.8). 순서는 정하지 않는다. */
    @Query("select p from Performance p join fetch p.venue join fetch p.work where p.id in :ids")
    List<Performance> findAllWithVenueAndWorkByIdIn(Collection<Long> ids);

    /**
     * 시작 시각이 [from, until)인 공연을 공연장·작품과 함께 시작 시각 오름차순, 같으면 id 오름차순으로 읽는다(입장 처리할 회차, spec 6.18).
     * 시작한 공연도 넣는다(입장 가능 시간은 날짜로만 정한다, spec 2.2).
     */
    @Query("""
            select p from Performance p join fetch p.venue join fetch p.work
            where p.startsAt >= :from and p.startsAt < :until order by p.startsAt asc, p.id asc""")
    List<Performance> findStartingBetweenWithVenueAndWork(Instant from, Instant until);
}
