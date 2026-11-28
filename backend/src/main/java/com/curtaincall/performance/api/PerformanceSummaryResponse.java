package com.curtaincall.performance.api;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

import com.curtaincall.performance.domain.Performance;

/**
 * spec 5 {@code PerformanceSummary}. {@code venue}는 공연장 이름이다. {@code posterUrl}은 포스터의 같은 출처 경로이거나 null이다
 * (null이어도 항목은 빠지지 않는다. 화면이 기본 이미지를 보여 준다).
 */
public record PerformanceSummaryResponse(long id, String title, String venue, Instant startsAt, int price, @Nullable String posterUrl) {

    public static PerformanceSummaryResponse from(Performance performance) {
        return new PerformanceSummaryResponse(
                performance.getId(),
                performance.getTitle(),
                performance.getVenue().getName(),
                performance.getStartsAt(),
                performance.getPrice(),
                performance.getPosterUrl());
    }
}
