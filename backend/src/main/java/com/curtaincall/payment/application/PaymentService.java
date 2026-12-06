package com.curtaincall.payment.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.curtaincall.auth.domain.UserRepository;
import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.hold.domain.Hold;
import com.curtaincall.hold.domain.HoldRepository;
import com.curtaincall.payment.application.PaymentOutcome.Approved;
import com.curtaincall.payment.application.PaymentOutcome.Rejected;
import com.curtaincall.payment.domain.OrderName;
import com.curtaincall.payment.domain.Payment;
import com.curtaincall.payment.domain.PaymentGatewayException;
import com.curtaincall.payment.domain.PaymentRepository;
import com.curtaincall.payment.domain.PaymentStatus;
import com.curtaincall.payment.domain.StoredResponse;
import com.curtaincall.payment.domain.TossPayments;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.performance.domain.Seat;
import com.curtaincall.performance.domain.SeatOrder;
import com.curtaincall.performance.domain.SeatRepository;
import com.curtaincall.queue.application.QueueService;
import com.curtaincall.reservation.application.ReservationDetail;
import com.curtaincall.reservation.application.ReservationNumbers;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;
import com.curtaincall.seatevent.domain.SeatChangeNotifier;

/**
 * 결제(spec 6.7): 결제 준비(주문 만들기)와 결제 승인(토스 승인, 예매 확정). 토스는 {@link TossPayments} 뒤에 있다(prod는 토스 테스트 모드, 그 밖은 가짜 토스).
 *
 * <p>결제 준비·승인은 대기열의 입장을 확인하지 않는다(R13, 입장이 끝나도 유효한 선점으로 결제한다). 승인이 예매를 만들어 커밋되면 입장을 반납한다(R12).
 *
 * <p>결제 준비는 잠그지 않는다. 선점·공연을 읽어 확인하고 READY 결제(주문)를 넣을 뿐이고, 승인이 잠근 뒤 다시 확인한다(spec 2.4).
 *
 * <p>결제 승인은 한 트랜잭션(READ COMMITTED)이다. 동시성은 DB 행 잠금으로 보장하고(spec 2.4, 결정 0100, 0572) JVM 안의 락은 쓰지 않는다.
 * 잠금 순서는 요청한 사용자 행 → 같은 주문 번호의 결제(주문) 행 → 선점 행 → 좌석(id 오름차순)이고, 현재 시각은 모든 잠금 뒤에 읽는다.
 * <ol>
 *   <li>사용자 행: 같은 사용자의 선점 생성·결제를 한 줄로 세운다(R2). 판정을 통과한 결제가 만료 시각을 넘겨 커밋돼도, 같은 사용자의 선점 생성은
 *       결제가 끝난 뒤에 보유 좌석 수를 센다.</li>
 *   <li>결제(주문) 행(R5): 같은 주문의 승인을 한 줄로 세운다. 나중 요청은 먼저 요청이 커밋한 저장한 응답을 읽는다. 주문 행은 결제 준비 때 이미 있다.</li>
 *   <li>선점 행: 같은 선점의 승인(다른 주문 포함)·해제를 한 줄로 세운다. 나중 요청은 앞 요청이 커밋한 PAID·RELEASED를 읽고 404다.</li>
 *   <li>좌석: 승인을 처리하는 동안 만료 시각이 지나도 다른 선점이 그 좌석을 가져가지 못한다(R4).</li>
 *   <li>현재 시각: 잠금을 기다리는 동안 만료 시각이 지났으면 만료로 판정한다. 판정을 통과했으면 토스 승인이 늦게 끝나도 결제를 마친다.
 *       토스 승인은 잠금을 잡은 트랜잭션 안에서 부른다(결정 0572의 3번).</li>
 * </ol>
 */
@Service
public class PaymentService {

    private final Clock clock;
    private final UserRepository userRepository;
    private final HoldRepository holdRepository;
    private final SeatRepository seatRepository;
    private final PerformanceRepository performanceRepository;
    private final ReservationRepository reservationRepository;
    private final PaymentRepository paymentRepository;
    private final TossPayments tossPayments;
    private final ReservationNumbers reservationNumbers;
    private final SeatChangeNotifier seatChangeNotifier;
    private final QueueService queueService;

    public PaymentService(Clock clock, UserRepository userRepository, HoldRepository holdRepository, SeatRepository seatRepository,
            PerformanceRepository performanceRepository, ReservationRepository reservationRepository, PaymentRepository paymentRepository,
            TossPayments tossPayments, ReservationNumbers reservationNumbers, SeatChangeNotifier seatChangeNotifier, QueueService queueService) {
        this.clock = clock;
        this.userRepository = userRepository;
        this.holdRepository = holdRepository;
        this.seatRepository = seatRepository;
        this.performanceRepository = performanceRepository;
        this.reservationRepository = reservationRepository;
        this.paymentRepository = paymentRepository;
        this.tossPayments = tossPayments;
        this.reservationNumbers = reservationNumbers;
        this.seatChangeNotifier = seatChangeNotifier;
        this.queueService = queueService;
    }

    /**
     * 결제 준비(spec 6.7). 오류 순서(401·400은 앞에서 끝난다): 404 NOT_FOUND(선점이 없음, 다른 사용자의 선점, 해제·결제된 선점) → 409 PERFORMANCE_STARTED(R7)
     * → 409 HOLD_EXPIRED(R4). 오류면 결제 행을 만들지 않는다. 통과하면 주문 번호(UUID)와 금액(가격 × 좌석 수)을 READY 결제로 저장한다.
     * 결제창을 열기 전에 알려 주려는 확인이고, 승인이 잠근 뒤 다시 확인한다.
     */
    @Transactional
    public PreparedOrder prepare(long userId, long holdId) {
        Hold hold = holdRepository.findWithSeatIdsById(holdId).filter(found -> found.isOpenFor(userId))
                .orElseThrow(PaymentService::holdNotFound);
        Instant now = clock.instant();
        Performance performance = performanceRepository.findWithVenueAndWorkById(hold.getPerformanceId()).orElseThrow();
        if (performance.hasStartedAt(now)) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        if (!hold.isValidAt(now)) {
            throw new ApiException(ErrorCode.HOLD_EXPIRED);
        }
        long amount = hold.amount(performance.getPrice());
        String orderId = UUID.randomUUID().toString();
        paymentRepository.save(Payment.ready(userId, hold.getId(), orderId, amount, now));
        return new PreparedOrder(orderId, OrderName.of(performance.getTitle(), hold.getSeatIds().size()), amount, tossPayments.checkout());
    }

    /**
     * 검증(400)을 통과한 결제 승인을 주문 번호(R5, spec 6.7.1)로 처리하고, 응답(상태 코드와 본문)을 돌려준다. 한 트랜잭션이다.
     *
     * <ul>
     *   <li>내 주문이 아니면(없는 주문 번호, 다른 사용자의 주문) 404 NOT_FOUND(ApiException)이고 아무것도 저장하지 않는다(저장할 내 결제 행이 없다).</li>
     *   <li>그 주문에 저장한 응답이 있으면: 결제 키·금액이 같으면 다시 처리하지 않고(토스도 부르지 않고) 저장한 응답을 그대로 돌려준다. 다르면 400 INVALID_INPUT.</li>
     *   <li>아니면 처리하고({@link #process}), 결과(201, 402, 404, 409)를 toResponse로 바꾼 응답을 요청과 함께 그 결제 행에 저장해 함께 커밋한다.</li>
     *   <li>금액 불일치(400), 결과 모름(502), 예상하지 못한 오류(500)는 예외로 끝나 트랜잭션이 되돌려지므로 아무것도 저장하지 않는다.
     *       같은 주문 번호로 다시 보내면 처음 온 요청처럼 처리하고, 토스에는 같은 토스 멱등 키로 보낸다.</li>
     * </ul>
     *
     * <p>응답의 모양(본문)은 API 계층이 정하므로 toResponse로 받는다. 저장은 같은 트랜잭션에서 해야 하므로 서비스 안에서 부른다(결정 0151).
     *
     * @param toResponse 결제 결과를 저장할 응답으로 바꾼다. 처음 응답과 다시 보낸 요청의 응답은 모두 이 값으로 만든다.
     */
    @Transactional
    public StoredResponse confirm(long userId, String orderId, String paymentKey, long amount,
            Function<PaymentOutcome, StoredResponse> toResponse) {
        // 토큰의 사용자 행이 없으면 잠글 행이 없다. 그 사용자의 주문도 없으므로 아래에서 404다.
        userRepository.lockById(userId);
        Payment payment = paymentRepository.lockByOrderId(orderId)
                .filter(found -> found.getUserId() == userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "주문을 찾을 수 없습니다."));

        Optional<StoredResponse> stored = payment.storedResponse();
        if (stored.isPresent()) {
            if (!payment.isSameConfirm(paymentKey, amount)) {
                throw new ApiException(ErrorCode.INVALID_INPUT, "이 주문에는 다른 결제 키나 금액의 승인 요청이 이미 처리됐습니다.");
            }
            return stored.get();
        }

        StoredResponse response = toResponse.apply(process(payment, paymentKey, amount));
        payment.storeResponse(paymentKey, amount, response);
        return response;
    }

    /**
     * 승인을 처리한다. 사용자 행과 결제(주문) 행은 {@link #confirm}이 이미 잠갔다. 결과(spec 6.7 오류 표 4~8번과 승인)를 돌려주고, 트랜잭션은 커밋된다.
     * <ul>
     *   <li>404 NOT_FOUND: 주문의 선점이 해제됐거나 이미 결제됨(다른 주문으로 결제된 경우 포함). 아무것도 바꾸지 않는다.</li>
     *   <li>409 PERFORMANCE_STARTED: 잠근 뒤의 현재 시각 ≥ 공연 startsAt(R7). 선점이 만료됐어도 이것이 먼저다. 토스를 부르지 않는다.</li>
     *   <li>409 HOLD_EXPIRED: 잠근 뒤의 현재 시각 ≥ expiresAt(R4). 토스를 부르지 않는다.</li>
     *   <li>400 INVALID_INPUT(예외): 요청 금액이 준비한 금액과 다름. 토스를 부르지 않고 저장하지 않는다.</li>
     *   <li>402 PAYMENT_FAILED: 토스가 거절함. 결제 FAILED만 남기고 선점·좌석·만료 시각은 그대로다.</li>
     *   <li>502 PAYMENT_GATEWAY_ERROR(예외): 토스의 결과를 모름. 되돌려 결제는 READY다. 토스에서 승인됐어도 그 자리에서 취소하지 않는다(결정 0572의 4번).</li>
     *   <li>승인(201): 선점 PAID, 좌석 SOLD(holdId 비움), 예매(CONFIRMED, 예매번호), 결제 SUCCEEDED(결제 키, 승인 시각). 예매·승인 시각은 판정 시각이다.
     *       커밋된 뒤 입장을 반납한다(R12, {@link #releaseAdmissionAfterCommit}).</li>
     * </ul>
     */
    private PaymentOutcome process(Payment payment, String paymentKey, long amount) {
        Optional<Hold> locked = holdRepository.lockById(payment.getHoldId()).filter(hold -> hold.isOpenFor(payment.getUserId()));
        if (locked.isEmpty()) {
            // 선점 조회·해제의 404(HoldService)와 같은 설명을 쓴다.
            return new Rejected(ErrorCode.NOT_FOUND, "선점을 찾을 수 없습니다.");
        }
        Hold hold = locked.get();
        List<Seat> seats = seatRepository.lockByPerformanceIdAndIdInOrderById(hold.getPerformanceId(), hold.getSeatIds());

        // 시작한 공연(R7)은 공연 단위 조건이라 선점 만료보다 먼저 본다(결정 0231). 같은 현재 시각으로 둘 다 판정한다.
        Instant now = clock.instant();
        Performance performance = performanceRepository.findWithVenueAndWorkById(hold.getPerformanceId()).orElseThrow();
        if (performance.hasStartedAt(now)) {
            return Rejected.of(ErrorCode.PERFORMANCE_STARTED);
        }
        if (!hold.isValidAt(now)) {
            return Rejected.of(ErrorCode.HOLD_EXPIRED);
        }
        if (amount != payment.getAmount()) {
            throw new ApiException(ErrorCode.INVALID_INPUT, "결제 금액이 주문 금액과 다릅니다.");
        }
        // 주문 정리는 선점 만료 뒤에만 닫으므로(spec 6.7.4) 유효한 선점의 주문은 언제나 READY다. 닫힌 주문으로 토스를 부르지 않는다.
        if (payment.getStatus() != PaymentStatus.READY) {
            throw new IllegalStateException("READY가 아닌 주문을 승인하려 했다: " + payment.getStatus());
        }

        TossPayments.ConfirmResult result = confirmInToss(payment, paymentKey);
        if (!result.approved()) {
            payment.fail();
            return Rejected.of(ErrorCode.PAYMENT_FAILED);
        }

        seats.forEach(seat -> seat.sell(hold.getId()));
        // 좌석 알림(R11): 같은 트랜잭션 안의 NOTIFY라 결제가 커밋되어야 전해진다(거절·거부·결과 모름은 좌석이 그대로라 보내지 않는다).
        seatChangeNotifier.seatsChanged(hold.getPerformanceId(), seats.stream().map(Seat::getId).toList());
        hold.pay(now);
        Reservation reservation = reservationRepository.save(Reservation.of(hold, amount, now, reservationNumbers.issue(now), payment.getId()));
        payment.approve(paymentKey, reservation.getId(), now, result.partialCancelable());
        releaseAdmissionAfterCommit(payment.getUserId(), performance);
        List<Seat> sortedSeats = seats.stream().sorted(SeatOrder.BY_ROW_AND_NUMBER).toList();
        return new Approved(payment.getId(), amount, new ReservationDetail(reservation, performance, sortedSeats));
    }

    /**
     * 이번 요청이 예매를 만든 승인(201)이 커밋되면 그 사용자의 그 공연 입장을 반납한다(R12, spec 2.3·2.6). 저장한 응답을 다시 줄 때는 여기에 오지 않는다.
     * 커밋 뒤라 DB 잠금을 쥔 채 Redis를 기다리지 않는다. 대기열이 응답하지 않아도 결제 응답은 그대로다(QueueService가 기록만 남긴다).
     */
    private void releaseAdmissionAfterCommit(long userId, Performance performance) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                queueService.releaseAfterPayment(userId, performance);
            }
        });
    }

    /** 토스 승인을 부른다. 결과를 모르면 502 PAYMENT_GATEWAY_ERROR(트랜잭션을 되돌린다). */
    private TossPayments.ConfirmResult confirmInToss(Payment payment, String paymentKey) {
        // READY인 결제는 늘 주문 번호가 있다(DB 제약 ck_payments_order_for_toss_states).
        String orderId = Objects.requireNonNull(payment.getOrderId());
        try {
            return tossPayments.confirm(new TossPayments.ConfirmRequest(orderId, paymentKey, payment.getAmount(), payment.confirmIdempotencyKey()));
        } catch (PaymentGatewayException e) {
            throw new ApiException(ErrorCode.PAYMENT_GATEWAY_ERROR, e);
        }
    }

    private static ApiException holdNotFound() {
        // 선점 조회·해제의 404(HoldService)와 같은 설명을 쓴다.
        return new ApiException(ErrorCode.NOT_FOUND, "선점을 찾을 수 없습니다.");
    }
}
