package com.curtaincall.performance.api;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.performance.application.PerformanceQueryService;

/** 작품별 공연 목록(spec 6.12, Issue #96). 공개 경로다(GET /api/works, 보안 설정은 SecurityConfig). */
@RestController
@RequestMapping("/api/works")
public class WorkController {

    private final PerformanceQueryService queryService;

    public WorkController(PerformanceQueryService queryService) {
        this.queryService = queryService;
    }

    /** spec 6.12. 작품은 첫 회차순, 회차는 시작하지 않은 것(R7)만 시작 시각순. 시작하지 않은 회차가 없는 작품은 나오지 않는다. 없으면 []. */
    @GetMapping
    public List<WorkSummaryResponse> list() {
        return queryService.findUpcomingWorks().stream().map(WorkSummaryResponse::from).toList();
    }
}
