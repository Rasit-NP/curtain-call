package com.curtaincall.reservation.application;

import java.security.SecureRandom;
import java.time.Instant;

import org.springframework.stereotype.Component;

import com.curtaincall.reservation.domain.ReservationNumber;
import com.curtaincall.reservation.domain.ReservationRepository;

/**
 * 결제가 예매를 만들 때 예매번호를 만든다(spec 2.1, 결정 0371). 무작위 숫자는 {@link SecureRandom}에서 뽑고, DB에 같은 예매번호가 있으면 다시 뽑는다
 * ({@link ReservationNumber#issue}). 결제 트랜잭션 안에서 부른다.
 *
 * <p>DB에 없음을 확인한 번호라도 커밋하지 않은 다른 결제가 같은 순간 같은 번호를 뽑았으면 유니크 제약이 막아 결제가 500으로 끝난다(멱등 기록도 되돌려져
 * 같은 키로 다시 보내면 처음처럼 처리된다, spec 6.7.1). 같은 한국 날짜에 1억 개 중 같은 값을 동시에 뽑아야 하는 일이라 받아들인다.
 */
@Component
public class ReservationNumbers {

    private final ReservationRepository reservationRepository;
    private final SecureRandom random = new SecureRandom();

    public ReservationNumbers(ReservationRepository reservationRepository) {
        this.reservationRepository = reservationRepository;
    }

    /** 예매 시각 reservedAt(한국 날짜)의 쓰이지 않은 예매번호. */
    public String issue(Instant reservedAt) {
        return ReservationNumber.issue(reservedAt, () -> random.nextInt(ReservationNumber.RANDOM_BOUND),
                reservationRepository::existsByReservationNumber);
    }
}
