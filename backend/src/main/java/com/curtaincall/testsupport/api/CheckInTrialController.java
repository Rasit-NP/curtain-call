package com.curtaincall.testsupport.api;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.performance.api.PerformanceSummaryResponse;
import com.curtaincall.performance.application.PerformanceGenerator;
import com.curtaincall.performance.domain.PerformanceRepository;

/**
 * 입장 처리 시험 회차 {@code POST /api/test-support/check-in-performance}(spec 6.9, R15, 결정 0705의 9번). 오늘(한국 날짜) 23:59에 id가 가장 작은 공연장에서 여는 회차를
 * 만들고(이미 있으면 그 회차) {@code 200 OK}로 그 회차의 {@code PerformanceSummary}를 준다. 본문은 없다.
 *
 * <p>E2E 시나리오 16과 k6 검사의 입장 처리 라운드가 입장 가능 시간(공연 당일) 안의 회차를 얻는 시험 장치다. 공연 주기 생성은 내일부터 만들고 시드의 공연은 지난 일시라
 * 새 임시 DB에는 오늘 회차가 없다. 공연 등록(spec 8장)이 아니다.
 *
 * <p>초기화({@link TestDataResetController})처럼 e2e 프로필에서만 등록하고 그 프로필에서만 토큰 없이 연다(SecurityConfig). 다른 프로필에서는 등록하지 않으므로
 * 토큰 없이 401 AUTH_REQUIRED, 유효한 토큰이면 404 NOT_FOUND다. 부른 쪽은 시작까지 10분보다 짧게 남았으면 그 날이 끝날 때까지 기다렸다 다시 부른다(spec 6.9).
 */
@Profile("e2e")
@RestController
@RequestMapping("/api/test-support")
public class CheckInTrialController {

    private final PerformanceGenerator performanceGenerator;
    private final PerformanceRepository performanceRepository;

    public CheckInTrialController(PerformanceGenerator performanceGenerator, PerformanceRepository performanceRepository) {
        this.performanceGenerator = performanceGenerator;
        this.performanceRepository = performanceRepository;
    }

    @PostMapping("/check-in-performance")
    public PerformanceSummaryResponse checkInPerformance() {
        long id = performanceGenerator.ensureCheckInTrial();
        return PerformanceSummaryResponse.from(performanceRepository.findWithVenueAndWorkById(id).orElseThrow());
    }
}
