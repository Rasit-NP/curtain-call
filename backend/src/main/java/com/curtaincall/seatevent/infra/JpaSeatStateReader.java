package com.curtaincall.seatevent.infra;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.hold.domain.Hold;
import com.curtaincall.hold.domain.HoldRepository;
import com.curtaincall.hold.domain.SeatAvailability;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.performance.domain.Seat;
import com.curtaincall.performance.domain.SeatRepository;
import com.curtaincall.performance.domain.SeatStatus;
import com.curtaincall.seatevent.application.SeatState;
import com.curtaincall.seatevent.application.SeatStateReader;

/**
 * 좌석의 API 상태를 공연 상세(spec 6.3, PerformanceQueryService)와 같은 판정({@link SeatAvailability})으로 읽는다.
 * 읽기 전용 트랜잭션 하나에서 잠그지 않고 읽고, 끝나면 DB 연결을 돌려준다. 좌석 알림 스레드(SeatEventLoop)가 부른다.
 */
@Component
@Transactional(readOnly = true)
public class JpaSeatStateReader implements SeatStateReader {

    private final PerformanceRepository performanceRepository;
    private final SeatRepository seatRepository;
    private final HoldRepository holdRepository;

    public JpaSeatStateReader(PerformanceRepository performanceRepository, SeatRepository seatRepository, HoldRepository holdRepository) {
        this.performanceRepository = performanceRepository;
        this.seatRepository = seatRepository;
        this.holdRepository = holdRepository;
    }

    @Override
    public Optional<Snapshot> load(long performanceId, Instant now) {
        return performanceRepository.findById(performanceId)
                .map(performance -> new Snapshot(performance.getStartsAt(),
                        states(seatRepository.findByPerformanceIdOrderByRowAndNumber(performanceId), now)));
    }

    @Override
    public List<SeatState> read(long performanceId, Collection<Long> seatIds, Instant now) {
        if (seatIds.isEmpty()) {
            return List.of();
        }
        return states(seatRepository.findByPerformanceIdAndIdIn(performanceId, seatIds), now);
    }

    private List<SeatState> states(List<Seat> seats, Instant now) {
        Map<Long, Hold> holders = holdRepository.findHoldersOf(seats);
        return seats.stream().map(seat -> {
            SeatStatus status = SeatAvailability.apiStatus(seat, holders, now);
            // API 상태가 HELD면 그 좌석을 잡은 유효한 선점이 있다. 그 만료 시각에 다시 판정해 알린다(R3).
            Instant expiresAt = status == SeatStatus.HELD ? holders.get(seat.getHoldId()).getExpiresAt() : null;
            return new SeatState(seat.getId(), seat.getRow(), seat.getNumber(), status, expiresAt);
        }).toList();
    }
}
