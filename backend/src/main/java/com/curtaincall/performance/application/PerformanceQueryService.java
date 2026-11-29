package com.curtaincall.performance.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.hold.domain.Hold;
import com.curtaincall.hold.domain.HoldRepository;
import com.curtaincall.hold.domain.SeatAvailability;
import com.curtaincall.performance.application.PerformanceDetail.SeatState;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.performance.domain.Seat;
import com.curtaincall.performance.domain.SeatRepository;

/**
 * 공연 조회(spec 6.2, 6.3)와 작품별 공연 목록(spec 6.12). 돌려주는 엔티티는 응답에 필요한 값(공연장, 작품 포함)을 모두 읽어 둔 상태다(open-in-view를 끔).
 *
 * <p>좌석 status는 API 상태다(spec 2.2, R3 지연 만료): 저장 상태가 HELD라도 좌석을 잡은 선점(holdId)이 조회 시각에 만료됐으면
 * AVAILABLE이다. 만료를 저장하지 않으므로 조회할 때마다 판정한다.
 *
 * <p>시작한 공연(R7, 현재 시각 ≥ startsAt)은 목록에서 빼고, 상세와 좌석은 409 PERFORMANCE_STARTED로 거절한다.
 */
@Service
@Transactional(readOnly = true)
public class PerformanceQueryService {

    private final Clock clock;
    private final PerformanceRepository performanceRepository;
    private final SeatRepository seatRepository;
    private final HoldRepository holdRepository;

    public PerformanceQueryService(Clock clock, PerformanceRepository performanceRepository, SeatRepository seatRepository,
            HoldRepository holdRepository) {
        this.clock = clock;
        this.performanceRepository = performanceRepository;
        this.seatRepository = seatRepository;
        this.holdRepository = holdRepository;
    }

    /** 시작하지 않은 공연(R7)만 시작 시각 오름차순, 같으면 id 오름차순. 없으면 빈 목록. */
    public List<Performance> findUpcoming() {
        return performanceRepository.findUpcomingWithVenueAndWork(clock.instant());
    }

    /**
     * 작품별 공연 목록(spec 6.12). 시작하지 않은 회차(R7)를 작품별로 묶는다. 작품의 회차는 시작 시각 오름차순, 같으면 id 오름차순이고,
     * 작품은 첫 회차의 시작 시각 오름차순, 같으면 작품 id 오름차순이다. 시작하지 않은 회차가 없는 작품은 넣지 않는다. 없으면 빈 목록.
     *
     * <p>회차는 공연 목록과 같은 쿼리로 읽어(경계 {@code startsAt > now}) 그 순서 그대로 작품별로 나눈다. 그래서 작품마다 첫 회차가 가장 이른 회차다.
     * 작품 순서는 첫 회차가 같은 시각일 때 회차 id가 아니라 작품 id로 정하므로 따로 정렬한다.
     */
    public List<UpcomingWork> findUpcomingWorks() {
        Map<Long, List<Performance>> performancesByWork = new LinkedHashMap<>();
        for (Performance performance : performanceRepository.findUpcomingWithVenueAndWork(clock.instant())) {
            performancesByWork.computeIfAbsent(performance.getWork().getId(), workId -> new ArrayList<>()).add(performance);
        }
        return performancesByWork.values().stream()
                .map(performances -> new UpcomingWork(performances.getFirst().getWork(), List.copyOf(performances)))
                .sorted(Comparator.comparing((UpcomingWork work) -> work.performances().getFirst().getStartsAt())
                        .thenComparing(work -> work.work().getId()))
                .toList();
    }

    /**
     * 오류 순서(spec 6.3, 400은 컨트롤러의 경로 값 해석): 404 NOT_FOUND(공연이 없음) → 409 PERFORMANCE_STARTED(시작한 공연, R7).
     * 시작한 공연은 좌석을 읽지 않는다. 좌석 상태와 R7 판정은 같은 현재 시각으로 한다.
     */
    public PerformanceDetail getDetail(long performanceId) {
        Performance performance = performanceRepository.findWithVenueAndWorkById(performanceId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "공연을 찾을 수 없습니다."));
        Instant now = clock.instant();
        if (performance.hasStartedAt(now)) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        List<Seat> seats = seatRepository.findByPerformanceIdOrderByRowAndNumber(performanceId);
        Map<Long, Hold> holders = holdRepository.findHoldersOf(seats);
        return new PerformanceDetail(performance, seats.stream()
                .map(seat -> new SeatState(seat, SeatAvailability.apiStatus(seat, holders, now)))
                .toList());
    }
}
