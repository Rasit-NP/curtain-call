package com.curtaincall.reservation.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;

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
import com.curtaincall.payment.domain.Payment;
import com.curtaincall.payment.domain.PaymentRepository;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;
import com.curtaincall.staff.domain.StaffMemberRepository;

/**
 * 예매 선물(spec 6.15, R10). 내 예매의 좌석을 골라 다른 사용자에게 닉네임으로 선물한다. 모든 좌석이면 예매를 그대로 넘기고(통째 선물),
 * 일부면 고른 좌석으로 받는 사람의 새 예매를 만든다(나눠 선물, {@link Reservation#splitOff}, 결정 0661). 한 트랜잭션(READ COMMITTED)에서 처리한다.
 *
 * <p>동시성은 DB 행 잠금으로 보장한다(spec 2.4, 결정 0401·0663). JVM 안의 락은 쓰지 않는다. 잠금 순서(사용자 행 → 결제 행 → 선점 행 → 예매 행 → 좌석) 중
 * 받는 사람의 사용자 행 → 예매 행만 잠근다. 나눠 선물의 새 예매 넣기와 예매 좌석 행 옮기기는 원래 예매 행을 잠근 채 한다.
 * <ol>
 *   <li>받는 사람의 사용자 행: 받는 사람의 선점·결제와 그 사람에게 오는 다른 선물이 이 행에서 한 줄로 선다. 나중 요청은 앞 요청이 커밋한 보유 좌석 수를 세므로
 *       받는 사람은 4석을 넘지 않는다. 결제가 만료 시각을 넘겨 커밋되는 경우도 같다(결정 0100의 결제·선점 생성과 같은 이유).</li>
 *   <li>예매 행: 같은 예매의 선물·취소·다른 선물(나눠 선물 포함)이 이 행에서 한 줄로 선다. 앞 요청이 옮겼거나 나눴거나 취소했으면 나중 요청은 잠근 뒤 그 값을 읽는다.
 *       그래서 같은 좌석이 두 번 옮겨지지 않는다.</li>
 *   <li>현재 시각: 모두 잠근 뒤 한 번 읽어 시작(R7)과 받는 사람의 유효한 선점(R2)에 같은 값을 쓴다.</li>
 * </ol>
 * 보낸 사람의 사용자 행은 잠그지 않는다(보낸 사람의 보유 좌석 수는 줄기만 한다). 좌석·선점·결제는 바꾸지 않으므로 잠그지 않는다.
 * 결제의 일부 취소 가능 여부는 승인 뒤 바뀌지 않으므로 잠그지 않고 읽는다(같은 결제의 다른 예매 취소가 토스를 기다리는 동안에도 나눌 수 있다).
 * 받는 사람은 잠그기 전에 닉네임으로 찾는다(닉네임은 바뀌지 않고 사용자는 지워지지 않는다). 받는 사람이 없거나 나면 사용자 행은 잠그지 않는다(오류로 끝날 요청이다).
 */
@Service
public class ReservationGiftService {

    private final Clock clock;
    private final UserRepository userRepository;
    private final ReservationRepository reservationRepository;
    private final PerformanceRepository performanceRepository;
    private final OwnedSeats ownedSeats;
    private final PaymentRepository paymentRepository;
    private final ReservationNumbers reservationNumbers;
    private final StaffMemberRepository staffMembers;

    public ReservationGiftService(Clock clock, UserRepository userRepository, ReservationRepository reservationRepository,
            PerformanceRepository performanceRepository, OwnedSeats ownedSeats, PaymentRepository paymentRepository,
            ReservationNumbers reservationNumbers, StaffMemberRepository staffMembers) {
        this.clock = clock;
        this.userRepository = userRepository;
        this.reservationRepository = reservationRepository;
        this.performanceRepository = performanceRepository;
        this.ownedSeats = ownedSeats;
        this.paymentRepository = paymentRepository;
        this.reservationNumbers = reservationNumbers;
        this.staffMembers = staffMembers;
    }

    /**
     * 오류 순서(spec 6.15, 401은 보안 설정, reservationId·seatIds 형식의 400은 컨트롤러): 400 INVALID_INPUT(닉네임이 없거나 규칙에 맞지 않음)
     * → 이미 이 받는 사람에게 선물함은 아무것도 바꾸지 않고 끝(204, 그 뒤 취소했거나 시작했어도) → 404 NOT_FOUND(없음, 다른 사용자의 예매, 취소한 예매)
     * → 409 PERFORMANCE_STARTED(R7) → 409 REGIFT_NOT_ALLOWED(선물받은 예매) → 409 RESERVATION_CHECKED_IN(입장한 예매, R15) → 409 RESERVATION_CHANGED(고른 좌석에 이 예매의 지금 좌석이 아닌 것이 있음)
     * → 409 SPLIT_GIFT_NOT_ALLOWED(일부를 골랐는데 결제가 일부 취소가 안 되는 결제) → 404 RECIPIENT_NOT_FOUND(없는 닉네임, 직원 계정) → 400 GIFT_TO_SELF
     * → 409 HOLD_LIMIT_EXCEEDED(받는 사람의 보유 좌석 수 + 선물할 좌석 수 &gt; 4). 취소 마감(R9)은 보지 않는다.
     * 거절은 아무것도 바꾸지 않는다. 통째 선물은 예매의 주인이 받는 사람으로 바뀌고 보낸 사람·선물한 시각이 남으며,
     * 나눠 선물은 고른 좌석으로 받는 사람의 새 예매(새 예매번호)를 만들고 이 예매에 남은 좌석과 금액을 남긴다(spec 2.3).
     * 통째·나눠 선물 모두 이 예매의 입장 코드를 새 값으로 바꾸고 바꾸기 전 값을 지난 입장 코드로 남기며, 나눠 선물로 생긴 예매는 또 다른 새 값을 받는다(R14, spec 2.7).
     * 거절과 이미 선물함(204)은 입장 코드를 바꾸지 않는다.
     *
     * @param recipientNickname 요청 본문의 받는 사람 닉네임(검사 전 값)
     * @param seatIds 선물할 좌석(집합으로 비교). null이면 이 예매의 모든 좌석(통째 선물, 지금 화면)
     */
    @Transactional
    public void gift(long senderId, long reservationId, @Nullable String recipientNickname, @Nullable Set<Long> seatIds) {
        String nickname = Nickname.parse(recipientNickname).orElseThrow(() -> new ApiException(ErrorCode.INVALID_INPUT));
        // 직원 계정은 없는 회원과 같다(spec 3.4, 결정 0701의 1번). 사용자 행도 잠그지 않는다.
        Optional<Long> recipientId = userRepository.findByNicknameIgnoringCase(nickname).map(User::getId).filter(id -> !staffMembers.isStaff(id));
        // 받는 사람이 있고 내가 아니면 그 사람의 사용자 행을 먼저 잠근다(잠금 순서의 맨 앞).
        recipientId.filter(id -> id != senderId).ifPresent(userRepository::lockById);
        Optional<Reservation> locked = reservationRepository.lockById(reservationId);

        // 아래 판정은 모두 잠근 뒤 읽은 값으로 한다. 이미 선물함은 보낸 사람이 나이고 지금 주인이 그 받는 사람일 때만이다.
        if (locked.isPresent() && recipientId.isPresent() && isAlreadyGiftedTo(locked.get(), senderId, recipientId.get(), seatIds)) {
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
        // 입장한 예매는 선물(나눠 선물 포함)할 수 없다(R10·R15). 예매 내용이 바뀜보다 먼저 알린다(다시 불러와도 선물할 수 없다, 결정 0703의 7번).
        if (reservation.isCheckedIn()) {
            throw new ApiException(ErrorCode.RESERVATION_CHECKED_IN);
        }
        // 고른 좌석은 모두 이 예매의 지금 좌석이어야 한다(다른 창에서 먼저 나눠 선물해 나간 좌석이 있으면 다시 불러오게 한다, 결정 0664).
        Set<Long> giftedSeatIds = seatIds == null ? reservation.getSeatIds() : seatIds;
        if (!reservation.getSeatIds().containsAll(giftedSeatIds)) {
            throw new ApiException(ErrorCode.RESERVATION_CHANGED);
        }
        boolean split = giftedSeatIds.size() < reservation.getSeatIds().size();
        Long paymentId = split ? splittablePaymentOf(reservation) : null;
        long recipient = recipientId.orElseThrow(() -> new ApiException(ErrorCode.RECIPIENT_NOT_FOUND));
        if (recipient == senderId) {
            throw new ApiException(ErrorCode.GIFT_TO_SELF);
        }
        // 받는 사람의 4석(R2)은 선물할 좌석 수로 센다(나눠 선물은 고른 좌석 수).
        if (!HoldLimit.allows(ownedSeats.count(recipient, reservation.getPerformanceId(), now), giftedSeatIds.size())) {
            throw new ApiException(ErrorCode.HOLD_LIMIT_EXCEEDED, "받는 사람이 이 공연에서 가질 수 있는 좌석(4석)을 넘습니다.");
        }

        if (paymentId == null) {
            reservation.giftTo(recipient, now);
            // 통째 선물: 선물하기 전의 QR 코드로는 입장할 수 없게 입장 코드를 바꾼다(R14).
            reservationRepository.retireEntryCode(reservation.getId(), now);
            return;
        }
        // 직전 판 백엔드가 결제 없이 만든 예매면 결제를 잇고 나눈다(V14). 새 예매번호의 날짜는 결제한 날짜(이 예매의 예매 시각)다(spec 2.1).
        reservation.linkPayment(paymentId);
        Reservation splitOff = reservation.splitOff(giftedSeatIds, recipient, now, reservationNumbers.issue(reservation.getReservedAt()));
        reservationRepository.save(splitOff);
        // 나눠 선물: 남은 좌석의 예매도 입장 코드를 바꾼다. 새 예매는 넣을 때 DB 기본값으로 따로 된 새 값을 받았다(R14).
        reservationRepository.retireEntryCode(reservation.getId(), now);
    }

    /**
     * 나눠 선물할 예매의 결제 id. 결제가 일부 취소가 안 되는 결제면(승인 응답의 isPartialCancelable이 false) 409 SPLIT_GIFT_NOT_ALLOWED다(결정 0662의 1번).
     * 결제 행은 잠그지 않는다(일부 취소 가능 여부는 승인 뒤 바뀌지 않는다, 결정 0663의 3번).
     */
    private long splittablePaymentOf(Reservation reservation) {
        // 모든 예매에는 승인된 결제가 있다(V4·V10·V14의 FK). 없으면 예상하지 못한 오류(500)다.
        long paymentId = reservationRepository.findPaymentIdOf(reservation.getId()).orElseThrow();
        Payment payment = paymentRepository.findById(paymentId).orElseThrow();
        if (!payment.isSplittable()) {
            throw new ApiException(ErrorCode.SPLIT_GIFT_NOT_ALLOWED);
        }
        return paymentId;
    }

    /**
     * 이미 이 받는 사람에게 선물함(spec 6.15 오류 표 3번). 취소했어도 같다.
     * <ul>
     *   <li>좌석 목록이 없으면: 이 예매의 보낸 사람이 나이고 지금 가진 사람이 그 받는 사람이다(지금 화면).</li>
     *   <li>좌석 목록이 있으면: 이 예매(통째 선물한 경우)나 이 예매에서 나뉜 예매 가운데 보낸 사람이 나이고, 지금 가진 사람이 그 받는 사람이며, 좌석이 같은 묶음인 예매가 있다.</li>
     * </ul>
     */
    private boolean isAlreadyGiftedTo(Reservation reservation, long senderId, long recipientId, @Nullable Set<Long> seatIds) {
        if (seatIds == null) {
            return isGiftOf(reservation, senderId, recipientId);
        }
        if (isGiftOf(reservation, senderId, recipientId) && reservation.getSeatIds().equals(seatIds)) {
            return true;
        }
        return reservationRepository.findWithSeatIdsBySplitFrom(reservation.getId()).stream()
                .anyMatch(split -> isGiftOf(split, senderId, recipientId) && split.getSeatIds().equals(seatIds));
    }

    private static boolean isGiftOf(Reservation reservation, long senderId, long recipientId) {
        Long giftedBy = reservation.getGiftedByUserId();
        return giftedBy != null && giftedBy == senderId && reservation.getUserId() == recipientId;
    }
}
