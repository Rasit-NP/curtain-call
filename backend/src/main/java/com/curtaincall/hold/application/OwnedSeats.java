package com.curtaincall.hold.application;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Component;

import com.curtaincall.hold.domain.Hold;
import com.curtaincall.hold.domain.HoldLimit;
import com.curtaincall.hold.domain.HoldRepository;
import com.curtaincall.hold.domain.HoldStatus;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;

/**
 * 보유 좌석 수(R2, spec 2.2)를 DB에서 읽어 센다: 같은 사용자·같은 공연의 유효한 선점의 좌석 + 지금 가진 취소하지 않은 예매의 좌석.
 * 선점 생성(R2)과 예매 선물의 받는 사람 4석(R10)이 함께 쓴다. 판정은 {@link HoldLimit}과 {@link Reservation#confirmedSeatCount}가 한다.
 *
 * <p>부르는 쪽은 그 사용자의 행을 먼저 잠근다(spec 2.4, 결정 0100·0401). 선점과 예매를 두 문장으로 읽어도 그 사이에 같은 사용자의 보유 좌석 수를 늘리는 요청
 * (선점 생성, 결제, 그 사람에게 오는 선물)은 같은 사용자 행에서 기다리므로 끼어들지 않는다. 줄이기만 하는 요청(해제, 취소, 그 사람이 보내는 선물)은 선점과 예매 중
 * 한쪽만 바꾸므로 끼어들어도 결과는 그 전이나 뒤 중 하나와 같다(결정 0361·0401).
 */
@Component
public class OwnedSeats {

    private final HoldRepository holdRepository;
    private final ReservationRepository reservationRepository;

    public OwnedSeats(HoldRepository holdRepository, ReservationRepository reservationRepository) {
        this.holdRepository = holdRepository;
        this.reservationRepository = reservationRepository;
    }

    /** 사용자 userId가 공연 performanceId에서 현재 시각 now에 가진 좌석 수. 예매는 지금 가진 사용자(선물받은 예매 포함)의 것으로 센다. */
    public long count(long userId, long performanceId, Instant now) {
        List<Hold> activeHolds = holdRepository.findByUserIdAndPerformanceIdAndStatus(userId, performanceId, HoldStatus.ACTIVE);
        long reservedSeats = Reservation.confirmedSeatCount(reservationRepository.findWithSeatIdsByUserIdAndPerformanceId(userId, performanceId));
        return HoldLimit.ownedSeatCount(activeHolds, reservedSeats, now);
    }
}
