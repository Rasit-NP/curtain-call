package com.curtaincall.reservation.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.auth.domain.Nickname;
import com.curtaincall.auth.domain.User;
import com.curtaincall.auth.domain.UserRepository;
import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.hold.application.OwnedSeats;
import com.curtaincall.hold.domain.HoldLimit;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;

/**
 * 예매 선물(spec 6.15, R10). 내 예매 전체를 다른 사용자에게 닉네임으로 선물한다. 한 트랜잭션(READ COMMITTED)에서 처리한다.
 *
 * <p>동시성은 DB 행 잠금으로 보장한다(spec 2.4, 결정 0401). JVM 안의 락은 쓰지 않는다. 잠금 순서(사용자 행 → 선점 행 → 예매 행 → 좌석) 중
 * 받는 사람의 사용자 행 → 예매 행만 잠근다.
 * <ol>
 *   <li>받는 사람의 사용자 행: 받는 사람의 선점·결제와 그 사람에게 오는 다른 선물이 이 행에서 한 줄로 선다. 나중 요청은 앞 요청이 커밋한 보유 좌석 수를 세므로
 *       받는 사람은 4석을 넘지 않는다. 결제가 만료 시각을 넘겨 커밋되는 경우도 같다(결정 0100의 결제·선점 생성과 같은 이유).</li>
 *   <li>예매 행: 같은 예매의 선물·취소·다른 선물이 이 행에서 한 줄로 선다. 앞 요청이 옮겼거나 취소했으면 나중 요청은 잠근 뒤 그 값을 읽는다.</li>
 *   <li>현재 시각: 모두 잠근 뒤 한 번 읽어 시작(R7)과 받는 사람의 유효한 선점(R2)에 같은 값을 쓴다.</li>
 * </ol>
 * 보낸 사람의 사용자 행은 잠그지 않는다(보낸 사람의 보유 좌석 수는 줄기만 한다). 좌석·선점·결제는 바꾸지 않으므로 잠그지 않는다.
 * 받는 사람은 잠그기 전에 닉네임으로 찾는다(닉네임은 바뀌지 않고 사용자는 지워지지 않는다). 받는 사람이 없거나 나면 사용자 행은 잠그지 않는다(오류로 끝날 요청이다).
 */
@Service
public class ReservationGiftService {

    private final Clock clock;
    private final UserRepository userRepository;
    private final ReservationRepository reservationRepository;
    private final PerformanceRepository performanceRepository;
    private final OwnedSeats ownedSeats;

    public ReservationGiftService(Clock clock, UserRepository userRepository, ReservationRepository reservationRepository,
            PerformanceRepository performanceRepository, OwnedSeats ownedSeats) {
        this.clock = clock;
        this.userRepository = userRepository;
        this.reservationRepository = reservationRepository;
        this.performanceRepository = performanceRepository;
        this.ownedSeats = ownedSeats;
    }

    /**
     * 오류 순서(spec 6.15, 401은 보안 설정, reservationId의 400은 컨트롤러의 경로 값 해석): 400 INVALID_INPUT(닉네임이 없거나 규칙에 맞지 않음)
     * → 이미 이 받는 사람에게 선물한 예매는 아무것도 바꾸지 않고 끝(204, 그 뒤 취소했거나 시작했어도) → 404 NOT_FOUND(없음, 다른 사용자의 예매, 취소한 예매)
     * → 409 PERFORMANCE_STARTED(R7) → 409 REGIFT_NOT_ALLOWED(선물받은 예매) → 404 RECIPIENT_NOT_FOUND → 400 GIFT_TO_SELF
     * → 409 HOLD_LIMIT_EXCEEDED(받는 사람의 보유 좌석 수 + 예매 좌석 수 &gt; 4). 취소 마감(R9)은 보지 않는다.
     * 거절은 아무것도 바꾸지 않는다. 성공하면 예매의 주인이 받는 사람으로 바뀌고 보낸 사람·선물한 시각이 남는다(spec 2.3).
     *
     * @param recipientNickname 요청 본문의 받는 사람 닉네임(검사 전 값)
     */
    @Transactional
    public void gift(long senderId, long reservationId, @Nullable String recipientNickname) {
        String nickname = Nickname.parse(recipientNickname).orElseThrow(() -> new ApiException(ErrorCode.INVALID_INPUT));
        Optional<Long> recipientId = userRepository.findByNicknameIgnoringCase(nickname).map(User::getId);
        // 받는 사람이 있고 내가 아니면 그 사람의 사용자 행을 먼저 잠근다(잠금 순서의 맨 앞).
        recipientId.filter(id -> id != senderId).ifPresent(userRepository::lockById);
        Optional<Reservation> locked = reservationRepository.lockById(reservationId);

        // 아래 판정은 모두 잠근 뒤 읽은 값으로 한다. 이미 선물함은 보낸 사람이 나이고 지금 주인이 그 받는 사람일 때만이다.
        if (locked.isPresent() && recipientId.isPresent() && isAlreadyGiftedTo(locked.get(), senderId, recipientId.get())) {
            return;
        }
        Reservation reservation = locked
                .filter(found -> found.getUserId() == senderId && !found.isCanceled())
                .orElseThrow(ReservationQueryService::reservationNotFound);

        // 예매·공연 단위 조건을 받는 사람 조건보다 먼저 본다(시작한 공연이 다시 선물보다 먼저, 결정 0231·0402).
        Instant now = clock.instant();
        Performance performance = performanceRepository.findWithVenueAndWorkById(reservation.getPerformanceId()).orElseThrow();
        if (performance.hasStartedAt(now)) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        if (reservation.isGifted()) {
            throw new ApiException(ErrorCode.REGIFT_NOT_ALLOWED);
        }
        long recipient = recipientId.orElseThrow(() -> new ApiException(ErrorCode.RECIPIENT_NOT_FOUND));
        if (recipient == senderId) {
            throw new ApiException(ErrorCode.GIFT_TO_SELF);
        }
        if (!HoldLimit.allows(ownedSeats.count(recipient, reservation.getPerformanceId(), now), reservation.getSeatIds().size())) {
            throw new ApiException(ErrorCode.HOLD_LIMIT_EXCEEDED, "받는 사람이 이 공연에서 가질 수 있는 좌석(4석)을 넘습니다.");
        }

        reservation.giftTo(recipient, now);
    }

    /** 이미 이 받는 사람에게 선물한 예매(spec 6.15 오류 표 3번): 보낸 사람이 나이고 지금 가진 사람이 그 받는 사람이다. 취소했어도 같다. */
    private static boolean isAlreadyGiftedTo(Reservation reservation, long senderId, long recipientId) {
        Long giftedBy = reservation.getGiftedByUserId();
        return giftedBy != null && giftedBy == senderId && reservation.getUserId() == recipientId;
    }
}
