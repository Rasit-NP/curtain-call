package com.curtaincall.performance.api;

import java.time.Instant;

import com.curtaincall.performance.application.UpcomingWork.UpcomingPerformance;
import com.curtaincall.performance.domain.Performance;

/**
 * spec 5 {@code WorkPerformance}. 작품별 공연 목록의 회차 하나다. {@code venue}는 공연장 이름, {@code price}는 1석 가격(원)이다.
 * {@code remainingSeats}는 요청 때의 서버 시계로 API 상태(spec 2.2)가 AVAILABLE인 좌석 수(만료된 선점의 좌석 포함), {@code totalSeats}는 좌석 상태와 관계없이
 * 그 회차의 좌석 수다(Issue #126).
 */
public record WorkPerformanceResponse(long id, Instant startsAt, String venue, int price, long remainingSeats, long totalSeats) {

    public static WorkPerformanceResponse from(UpcomingPerformance upcoming) {
        Performance performance = upcoming.performance();
        return new WorkPerformanceResponse(performance.getId(), performance.getStartsAt(), performance.getVenue().getName(),
                performance.getPrice(), upcoming.remainingSeats(), upcoming.totalSeats());
    }
}
