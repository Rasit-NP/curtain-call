package com.curtaincall.performance.api;

import java.time.Instant;

import com.curtaincall.performance.domain.Performance;

/** spec 5 {@code WorkPerformance}. 작품별 공연 목록의 회차 하나다. {@code venue}는 공연장 이름, {@code price}는 1석 가격(원)이다. */
public record WorkPerformanceResponse(long id, Instant startsAt, String venue, int price) {

    public static WorkPerformanceResponse from(Performance performance) {
        return new WorkPerformanceResponse(
                performance.getId(), performance.getStartsAt(), performance.getVenue().getName(), performance.getPrice());
    }
}
