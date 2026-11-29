package com.curtaincall.reservation.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.performance.domain.Seat;
import com.curtaincall.performance.domain.SeatOrder;
import com.curtaincall.performance.domain.SeatRepository;
import com.curtaincall.reservation.domain.Cancellation;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;

/**
 * 내 예매(spec 6.8)와 내 예매 상세(spec 6.14). 잠그지 않고 읽는다. 취소한 예매(R9)는 둘 다 나오지 않는다(목록에서 빠지고 상세는 404).
 * 공연이 시작했어도 그대로 준다(R7).
 *
 * <p>내 예매는 예매(좌석 목록 포함), 공연(공연장 포함), 좌석을 각각 한 번에 읽어 예매 수만큼 조회가 늘지 않게 한다.
 */
@Service
@Transactional(readOnly = true)
public class ReservationQueryService {

    private final Clock clock;
    private final ReservationRepository reservationRepository;
    private final PerformanceRepository performanceRepository;
    private final SeatRepository seatRepository;

    public ReservationQueryService(Clock clock, ReservationRepository reservationRepository, PerformanceRepository performanceRepository,
            SeatRepository seatRepository) {
        this.clock = clock;
        this.reservationRepository = reservationRepository;
        this.performanceRepository = performanceRepository;
        this.seatRepository = seatRepository;
    }

    /** 사용자의 취소하지 않은 예매를 reservedAt 내림차순(같으면 id 내림차순)으로. 좌석은 row, number 오름차순이다(spec 5). 없으면 빈 목록. */
    public List<ReservationDetail> findMine(long userId) {
        List<Reservation> reservations = reservationRepository.findWithSeatIdsByUserIdLatestFirst(userId);
        if (reservations.isEmpty()) {
            return List.of();
        }
        Set<Long> performanceIds = reservations.stream().map(Reservation::getPerformanceId).collect(Collectors.toSet());
        Map<Long, Performance> performances = performanceRepository.findAllWithVenueAndWorkByIdIn(performanceIds).stream()
                .collect(Collectors.toMap(Performance::getId, Function.identity()));
        Set<Long> seatIds = reservations.stream().flatMap(r -> r.getSeatIds().stream()).collect(Collectors.toSet());
        Map<Long, Seat> seats = seatRepository.findAllById(seatIds).stream()
                .collect(Collectors.toMap(Seat::getId, Function.identity()));
        return reservations.stream()
                .map(reservation -> new ReservationDetail(
                        reservation,
                        performances.get(reservation.getPerformanceId()),
                        reservation.getSeatIds().stream().map(seats::get).sorted(SeatOrder.BY_ROW_AND_NUMBER).toList()))
                .toList();
    }

    /**
     * 내 예매 상세(spec 6.14). 오류(400은 컨트롤러의 경로 값 해석): 404 NOT_FOUND(예매가 없음, 다른 사용자의 예매, 취소한 예매).
     *
     * <p>seatMap은 그 공연의 모든 좌석(row, number 오름차순)이고, 내 좌석은 그중 이 예매의 좌석이다(같은 순서). cancellation은 한 번 읽은 현재 시각으로
     * 판정한다(R9, 한 요청 안에서는 같은 현재 시각, 결정 0233). 공연이 시작했으면 CLOSED이고 나머지는 그대로다(R7).
     */
    public ReservationTicket getDetail(long userId, long reservationId) {
        Reservation reservation = reservationRepository.findWithSeatIdsById(reservationId)
                .filter(found -> found.getUserId() == userId && !found.isCanceled())
                .orElseThrow(ReservationQueryService::reservationNotFound);
        Performance performance = performanceRepository.findWithVenueAndWorkById(reservation.getPerformanceId()).orElseThrow();
        List<Seat> seatMap = seatRepository.findByPerformanceIdOrderByRowAndNumber(reservation.getPerformanceId());
        List<Seat> mine = seatMap.stream().filter(seat -> reservation.getSeatIds().contains(seat.getId())).toList();
        return new ReservationTicket(new ReservationDetail(reservation, performance, mine), Cancellation.at(performance, clock.instant()), seatMap);
    }

    /** 예매 상세·취소의 404(spec 6.13, 6.14). 선점의 404(HoldService)와 같은 꼴의 설명을 쓴다. */
    static ApiException reservationNotFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "예매를 찾을 수 없습니다.");
    }
}
