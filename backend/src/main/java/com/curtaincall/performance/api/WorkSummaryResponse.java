package com.curtaincall.performance.api;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.curtaincall.performance.application.UpcomingWork;
import com.curtaincall.performance.domain.Work;

/**
 * spec 5 {@code WorkSummary}. {@code posterUrl}은 작품 포스터의 같은 출처 경로이거나 null이다(null이어도 항목은 빠지지 않는다).
 * {@code performances}는 시작하지 않은 회차(R7)만 시작 시각 오름차순, 같으면 id 오름차순이다.
 */
public record WorkSummaryResponse(long id, String title, @Nullable String posterUrl, List<WorkPerformanceResponse> performances) {

    public static WorkSummaryResponse from(UpcomingWork upcoming) {
        Work work = upcoming.work();
        return new WorkSummaryResponse(
                work.getId(),
                work.getTitle(),
                work.getPosterUrl(),
                upcoming.performances().stream().map(WorkPerformanceResponse::from).toList());
    }
}
