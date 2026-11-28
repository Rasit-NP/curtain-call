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
 * 공연(spec 2.1). 날짜와 시간이 정해진 한 회차다. {@code price}는 1석 가격(원)이고 전석이 같다. {@code posterUrl}은 작품 포스터의 경로다.
 * 같은 공연장에 같은 시작 시각의 공연은 하나뿐이다(DB 유니크 제약, 공연 주기 생성이 이것으로 중복을 건너뛴다).
 */
@Entity
@Table(name = "performances")
public class Performance {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 200)
    private String title;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private Venue venue;

    @Column(name = "starts_at", nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private int price;

    /** 포스터의 같은 출처 경로(예: /posters/small-room-hamlet.svg). 없으면 null이고 화면이 기본 이미지를 보여 준다(spec 5). */
    @Column(name = "poster_url", length = 200)
    private @Nullable String posterUrl;

    protected Performance() {
    }

    /** 포스터 없는 공연. 공연은 SQL(시드, 공연 주기 생성)로 만들고, 이 생성자는 판정 단위 테스트가 쓴다. */
    public Performance(String title, Venue venue, Instant startsAt, int price) {
        this.title = title;
        this.venue = venue;
        this.startsAt = startsAt;
        this.price = price;
    }

    public Long getId() {
        return id;
    }

    public String getTitle() {
        return title;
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

    public @Nullable String getPosterUrl() {
        return posterUrl;
    }

    /**
     * R7(spec 2.2): 현재 시각이 시작 시각과 같거나 이후면 시작한 공연이다. 시작한 공연은 공연 상세와 좌석·선점·결제를 409 PERFORMANCE_STARTED로
     * 거절한다. 공연 목록은 같은 경계를 쿼리로 거른다({@link PerformanceRepository#findUpcomingWithVenue}: {@code startsAt > now}).
     */
    public boolean hasStartedAt(Instant now) {
        return !now.isBefore(startsAt);
    }
}
