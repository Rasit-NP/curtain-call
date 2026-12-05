package com.curtaincall.reservation.application;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.auth.domain.User;
import com.curtaincall.auth.domain.UserRepository;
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
 * 공연이 시작했어도 그대로 준다(R7). 예매는 지금 가진 사용자(userId)로 찾으므로 선물한 예매(R10)는 보낸 사람에게 나오지 않고 받는 사람에게 나온다.
 * 선물받은 예매는 보낸 사람의 지금 닉네임(giftedBy)을 함께 준다. 둘 다 예매의 결제가 나눠 선물할 수 있는 결제인지(splittable, 결정 0662의 1번)를 준다.
 *
 * <p>내 예매는 예매(좌석 목록 포함), 공연(공연장 포함), 좌석, 보낸 사람을 각각 한 번에 읽어 예매 수만큼 조회가 늘지 않게 한다.
 */
@Service
@Transactional(readOnly = true)
public class ReservationQueryService {

    private final Clock clock;
    private final ReservationRepository reservationRepository;
    private final PerformanceRepository performanceRepository;
    private final SeatRepository seatRepository;
    private final UserRepository userRepository;

    public ReservationQueryService(Clock clock, ReservationRepository reservationRepository, PerformanceRepository performanceRepository,
            SeatRepository seatRepository, UserRepository userRepository) {
        this.clock = clock;
        this.reservationRepository = reservationRepository;
        this.performanceRepository = performanceRepository;
        this.seatRepository = seatRepository;
        this.userRepository = userRepository;
    }

    /**
     * 사용자가 지금 가진 취소하지 않은 예매(선물받은 예매 포함)를 reservedAt(결제한 시각) 내림차순(같으면 id 내림차순)으로. 좌석은 row, number 오름차순이다(spec 5).
     * 없으면 빈 목록.
     */
    public List<MyReservation> findMine(long userId) {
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
        Set<Long> senderIds = reservations.stream().map(Reservation::getGiftedByUserId).filter(Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> senderNicknames = senderIds.isEmpty() ? Map.of() : userRepository.findAllById(senderIds).stream()
                .collect(Collectors.toMap(User::getId, User::getNickname));
        Set<Long> unsplittable = Set.copyOf(reservationRepository.findIdsWithUnsplittablePayment(
                reservations.stream().map(Reservation::getId).toList()));
        return reservations.stream()
                .map(reservation -> new MyReservation(
                        new ReservationDetail(
                                reservation,
                                performances.get(reservation.getPerformanceId()),
                                reservation.getSeatIds().stream().map(seats::get).sorted(SeatOrder.BY_ROW_AND_NUMBER).toList()),
                        senderNickname(reservation, senderNicknames),
                        !unsplittable.contains(reservation.getId())))
                .toList();
    }

    /**
     * 내 예매 상세(spec 6.14). 오류(400은 컨트롤러의 경로 값 해석): 404 NOT_FOUND(예매가 없음, 다른 사용자의 예매(다른 사람에게 선물한 예매 포함), 취소한 예매).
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
        Long senderId = reservation.getGiftedByUserId();
        Map<Long, String> senderNicknames = senderId == null ? Map.of()
                : userRepository.findById(senderId).stream().collect(Collectors.toMap(User::getId, User::getNickname));
        boolean splittable = reservationRepository.findIdsWithUnsplittablePayment(List.of(reservation.getId())).isEmpty();
        return new ReservationTicket(new ReservationDetail(reservation, performance, mine), Cancellation.at(performance, clock.instant()), seatMap,
                senderNickname(reservation, senderNicknames), splittable);
    }

    /** 선물받은 예매(R10)면 보낸 사람의 닉네임, 아니면 null. 보낸 사람은 지워지지 않으므로(사용자를 지우는 기능이 없다) 늘 찾는다. */
    private static @Nullable String senderNickname(Reservation reservation, Map<Long, String> nicknames) {
        Long senderId = reservation.getGiftedByUserId();
        if (senderId == null) {
            return null;
        }
        String nickname = nicknames.get(senderId);
        if (nickname == null) {
            throw new IllegalStateException("예매를 선물한 사용자를 찾지 못했다: " + senderId);
        }
        return nickname;
    }

    /** 예매 상세·취소·선물의 404(spec 6.13~6.15). 선점의 404(HoldService)와 같은 꼴의 설명을 쓴다. */
    static ApiException reservationNotFound() {
        return new ApiException(ErrorCode.NOT_FOUND, "예매를 찾을 수 없습니다.");
    }
}
