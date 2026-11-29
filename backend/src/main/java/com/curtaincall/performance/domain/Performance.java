package com.curtaincall.performance.domain;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * 공연(spec 2.1). 날짜와 시간이 정해진 한 회차다. 작품({@link Work})을 가리키고, 제목과 포스터는 작품의 것이다(Issue #96).
 * 장소(공연장)와 {@code price}(1석 가격, 원, 전석이 같다)는 회차마다 가진다.
 * 같은 공연장에 같은 시작 시각의 공연은 하나뿐이다(DB 유니크 제약, 공연 주기 생성이 이것으로 중복을 건너뛴다).
 *
 * <p>공연을 읽는 쿼리는 응답에 필요한 공연장과 작품을 함께 읽는다(open-in-view를 끔, {@link PerformanceRepository}).
 */
@Entity
@Table(name = "performances")
public class Performance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "work_id", nullable = false)
    private Work work;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private Venue venue;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private int price;

    protected Performance() {
    }

    /** 작품 work의 공연. 공연은 SQL(시드, 공연 주기 생성)로 만들고, 이 생성자는 판정 단위 테스트가 쓴다. */
    public Performance(Work work, Venue venue, Instant startsAt, int price) {
        this.work = work;
        this.venue = venue;
        this.startsAt = startsAt;
        this.price = price;
    }

    public Long getId() {
        return id;
    }

    public Work getWork() {
        return work;
    }

    /** 작품의 제목. 공연 응답의 {@code title}이다(spec 5). */
    public String getTitle() {
        return work.getTitle();
    }

    public Venue getVenue() {
        return venue;
    }

    public Instant getStartsAt() {
        return startsAt;
    }

    public int getPrice() {
        return price;
    }

    /** 작품 포스터의 같은 출처 경로이거나 null. 공연 응답의 {@code posterUrl}이다(spec 5). */
    public @Nullable String getPosterUrl() {
        return work.getPosterUrl();
    }

    /**
     * R7(spec 2.2): 현재 시각이 시작 시각과 같거나 이후면 시작한 공연이다. 시작한 공연은 공연 상세와 좌석·선점·결제를 409 PERFORMANCE_STARTED로
     * 거절한다. 공연 목록과 작품별 공연 목록은 같은 경계를 쿼리로 거른다
     * ({@link PerformanceRepository#findUpcomingWithVenueAndWork}: {@code startsAt > now}).
     */
    public boolean hasStartedAt(Instant now) {
        return !now.isBefore(startsAt);
    }
}
