package com.curtaincall.reservation.application;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.payment.domain.Payment;
import com.curtaincall.payment.domain.PaymentGatewayException;
import com.curtaincall.payment.domain.PaymentRepository;
import com.curtaincall.payment.domain.PaymentStatus;
import com.curtaincall.payment.domain.TossPayments;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.performance.domain.Seat;
import com.curtaincall.performance.domain.SeatRepository;
import com.curtaincall.reservation.domain.Cancellation;
import com.curtaincall.reservation.domain.Reservation;
import com.curtaincall.reservation.domain.ReservationRepository;
import com.curtaincall.seatevent.domain.SeatChangeNotifier;

/**
 * 예매 취소(spec 6.13, R9). 내 예매 하나를 취소하고 그 예매의 금액을 환불한다(토스 결제 취소, 나뉜 예매는 일부 취소, 예전 결제는 토스 없이, spec 6.7.3).
 * 한 트랜잭션(READ COMMITTED)에서 처리한다. 내 예매는 지금 가진 예매다: 선물받은 예매(R10, 나눠 선물로 생긴 예매 포함)는 받는 사람이 취소하고 환불은 결제한 사용자에게 하며,
 * 선물한 예매는 보낸 사람에게 다른 사용자의 예매(404)다.
 *
 * <p>동시성은 DB 행 잠금으로 보장한다(spec 2.4, 결정 0361·0663). JVM 안의 락은 쓰지 않는다. 잠금 순서(사용자 행 → 결제 행 → 선점 행 → 예매 행 → 좌석) 중
 * 결제 행 → 예매 행 → 그 예매의 좌석(id 오름차순)만 잠근다. 취소는 보유 좌석 수를 줄이기만 하므로 사용자 행을, 선점을 바꾸지 않으므로 선점 행을 잠그지 않는다.
 * <ol>
 *   <li>결제 행: 같은 결제에서 나온 예매들(나눠 선물)의 취소를 한 줄로 세운다. 토스 일부 취소가 같은 결제에 겹치지 않고, 마지막 예매의 취소만 결제를 REFUNDED로 바꾼다.
 *       어느 결제인지는 잠그기 전에 예매에서 읽는다(예매의 결제는 만든 뒤 바뀌지 않는다).</li>
 *   <li>예매 행: 같은 예매의 취소·선물을 한 줄로 세운다. 앞 요청이 취소를 마쳤으면 나중 요청은 CANCELED를 읽고 환불 없이 204로 끝나므로 환불은 한 번이다.
 *       앞 요청이 나눠 선물했으면 나중 요청은 줄어든 좌석을 읽어, 확인 창의 좌석과 다르면 409 RESERVATION_CHANGED다.</li>
 *   <li>좌석: 토스 결제 취소를 기다리는 동안 그 좌석을 담은 선점은 취소가 끝날 때까지 기다렸다가, 승인됐으면 선점되고 거절됐으면 SOLD를 읽어 409다.</li>
 *   <li>현재 시각: 모두 잠근 뒤 한 번 읽는다. 잠금을 기다리는 동안 마감이 지났으면 거절하고, 판정을 통과했으면 토스 결제 취소가 늦게 끝나도 취소를 마친다.</li>
 * </ol>
 */
@Service
public class ReservationCancelService {

    /** 토스 결제 취소의 사유({@code cancelReason}, 결정 0571의 4번). */
    static final String CANCEL_REASON = "예매 취소";

    private final Clock clock;
    private final ReservationRepository reservationRepository;
    private final SeatRepository seatRepository;
    private final PerformanceRepository performanceRepository;
    private final PaymentRepository paymentRepository;
    private final TossPayments tossPayments;
    private final SeatChangeNotifier seatChangeNotifier;

    public ReservationCancelService(Clock clock, ReservationRepository reservationRepository, SeatRepository seatRepository,
            PerformanceRepository performanceRepository, PaymentRepository paymentRepository, TossPayments tossPayments,
            SeatChangeNotifier seatChangeNotifier) {
        this.clock = clock;
        this.reservationRepository = reservationRepository;
        this.seatRepository = seatRepository;
        this.performanceRepository = performanceRepository;
        this.paymentRepository = paymentRepository;
        this.tossPayments = tossPayments;
        this.seatChangeNotifier = seatChangeNotifier;
    }

    /**
     * 오류 순서(spec 6.13, 401은 보안 설정, 400은 컨트롤러): 404 NOT_FOUND(예매가 없음, 다른 사용자의 예매(선물한 예매 포함))
     * → 이미 취소한 예매이고 확인 창의 좌석이 없거나 같으면 아무것도 바꾸지 않고 끝(204, 시작한 공연이어도) → 409 PERFORMANCE_STARTED(R7)
     * → 409 RESERVATION_CHECKED_IN(입장한 예매, R15) → 409 RESERVATION_CHANGED(확인 창의 좌석이 이 예매의 지금 좌석과 다름, 결정 0664) → 409 CANCEL_DEADLINE_PASSED(R9)
     * → 402 REFUND_FAILED({@link CancelOutcome#REFUND_DECLINED}) → 502 PAYMENT_GATEWAY_ERROR. 409·402·502는 예매·좌석·결제의 상태를 바꾸지 않고
     * (402는 토스 거절 횟수만 올려 커밋한다, 결정 0582·0662의 3번), 409는 토스 결제 취소를 부르지 않는다.
     * 승인되면 예매 CANCELED(+취소 시각), 좌석 AVAILABLE이고, 그 결제에 취소하지 않은 예매가 남지 않았으면 결제 REFUNDED다. 선점은 PAID 그대로다(spec 2.3).
     *
     * @param seatIds 확인 창이 보여 준 좌석(집합으로 비교). null이면 지금 좌석 그대로 취소한다(지금 화면)
     */
    @Transactional
    public CancelOutcome cancel(long userId, long reservationId, @Nullable Set<Long> seatIds) {
        // 결제 행 → 예매 행 순서로 잠근다(결정 0663). 어느 결제인지는 잠그기 전에 읽는다(예매의 결제는 바뀌지 않는다).
        // 예매가 없으면 404다. 예매는 있는데 결제를 찾을 수 없으면(예매의 결제 열도, 그 예매를 가리키는 결제도 없음) 예상하지 못한 오류(500)다.
        long paymentId = reservationRepository.findPaymentIdOf(reservationId).orElseThrow(() -> reservationRepository.existsById(reservationId)
                ? new IllegalStateException("결제를 찾을 수 없는 예매다: " + reservationId)
                : ReservationQueryService.reservationNotFound());
        // 예매가 가리키는 결제는 늘 있다(FK). 없으면 예상하지 못한 오류(500)다.
        Payment payment = paymentRepository.lockById(paymentId).orElseThrow();
        Reservation reservation = reservationRepository.lockById(reservationId)
                .filter(found -> found.getUserId() == userId)
                .orElseThrow(ReservationQueryService::reservationNotFound);
        // 직전 판 백엔드가 결제 없이 만든 예매면 결제를 잇는다(V14). 다른 결제가 이어져 있으면 예외다.
        reservation.linkPayment(payment.getId());

        boolean sameSeats = seatIds == null || seatIds.equals(reservation.getSeatIds());
        if (reservation.isCanceled() && sameSeats) {
            return CancelOutcome.CANCELED;
        }
        List<Seat> seats = reservation.isCanceled()
                ? List.of()
                : seatRepository.lockByPerformanceIdAndIdInOrderById(reservation.getPerformanceId(), reservation.getSeatIds());

        // 시작(R7)·좌석 확인·마감(R9)은 모두 잠근 뒤 한 번 읽은 현재 시각과 값으로 판정한다. 시작했으면 먼저 알린다(현장에서도 취소할 수 없다).
        // 좌석이 다르면 마감보다 먼저 알린다(화면이 지금 예매를 다시 불러와야 맞는 좌석·금액과 현장 취소 안내를 보인다, spec 6.13).
        Instant now = clock.instant();
        Performance performance = performanceRepository.findWithVenueAndWorkById(reservation.getPerformanceId()).orElseThrow();
        Cancellation cancellation = Cancellation.at(performance, now);
        if (cancellation == Cancellation.CLOSED) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        // 입장한 예매는 취소할 수 없다(R9·R15). 토스를 부르지 않는다. 예매 내용이 바뀜보다 먼저 알린다(다시 불러와도 취소할 수 없다, 결정 0703의 7번).
        if (reservation.isCheckedIn()) {
            throw new ApiException(ErrorCode.RESERVATION_CHECKED_IN);
        }
        if (!sameSeats) {
            throw new ApiException(ErrorCode.RESERVATION_CHANGED);
        }
        if (cancellation == Cancellation.ON_SITE) {
            throw new ApiException(ErrorCode.CANCEL_DEADLINE_PASSED);
        }

        // 환불은 그 예매의 결제(결제한 사용자)로 그 예매의 금액만큼 한다. 선물받은 예매(R10)를 받는 사람이 취소해도 결제한 보낸 사람에게 환불한다(spec 6.7.3).
        if (!refund(payment, reservation)) {
            // 토스가 취소를 거절했다. 예매·좌석·결제는 그대로 두고, 다음 취소가 새 토스 멱등 키로 보내도록 거절 횟수만 남겨 커밋한다(결정 0582).
            // 원래 예매는 결제 행에, 나눠 선물로 생긴 예매는 그 예매 행에 센다(결정 0662의 3번).
            if (reservation.isSplit()) {
                reservation.recordCancelDecline();
            } else {
                payment.recordCancelDecline();
            }
            return CancelOutcome.REFUND_DECLINED;
        }

        reservation.cancel(now);
        seats.forEach(Seat::cancelSale);
        // 같은 결제의 다른 예매 취소는 결제 행에서 한 줄로 서므로, 이 판정은 앞 취소가 커밋한 값을 본다(결정 0663의 2번).
        // 이미 REFUNDED인 결제는 그대로 둔다: 되돌린 동안 직전 판 백엔드가 나뉜 원래 예매를 취소하며 결제를 REFUNDED로 바꾼 뒤 나뉜 예매를 취소하는 경우다(결정 0674).
        if (payment.getStatus() != PaymentStatus.REFUNDED
                && !reservationRepository.existsOtherConfirmedOfPayment(payment.getId(), reservation.getId())) {
            payment.refund();
        }
        // 좌석 알림(R11): 같은 트랜잭션 안의 NOTIFY라 취소가 커밋되어야 전해진다(환불 거절·거부는 좌석이 그대로라 보내지 않는다).
        seatChangeNotifier.seatsChanged(reservation.getPerformanceId(), seats.stream().map(Seat::getId).toList());
        return CancelOutcome.CANCELED;
    }

    /** 취소 요청의 결과. 컨트롤러가 {@link #REFUND_DECLINED}를 402 REFUND_FAILED로 응답한다. */
    public enum CancelOutcome {
        /** 취소함(이미 취소한 예매 포함, 204). */
        CANCELED,
        /** 토스가 결제 취소를 거절함(402 REFUND_FAILED). 예매·좌석·결제는 그대로이고 거절 횟수만 커밋했다. */
        REFUND_DECLINED
    }

    /**
     * 그 예매의 금액을 환불한다(spec 6.7.3, 결정 0662). 토스 결제(결제 키가 있음)면 토스 결제 취소를 부른다: 나뉜 적 없는 예매는 금액 없이(전액), 나뉜 예매는 그 예매의 금액으로(일부).
     * 토스 멱등 키는 원래 예매면 결제의 키({@code cancel-{결제 id}}), 나눠 선물로 생긴 예매면 그 예매의 키({@code cancel-{결제 id}-r{예매 id}})다.
     * 예전 결제(토스로 바꾸기 전의 모의 결제, 결제 키 없음)면 토스를 부르지 않고 곧바로 환불 승인으로 본다(결정 0570의 4번, 0662의 5번).
     *
     * @return 환불이 승인됐으면 true, 토스가 취소를 거절했으면 false
     * @throws ApiException 502 PAYMENT_GATEWAY_ERROR(결과를 모름). 트랜잭션을 되돌려 예매·좌석·결제는 그대로다.
     */
    private boolean refund(Payment payment, Reservation reservation) {
        Optional<String> paymentKey = payment.tossPaymentKey();
        if (paymentKey.isEmpty()) {
            return true;
        }
        String idempotencyKey = reservation.isSplit() ? reservation.splitCancelIdempotencyKey() : payment.cancelIdempotencyKey();
        TossPayments.CancelResult result;
        try {
            result = tossPayments.cancel(new TossPayments.CancelRequest(paymentKey.get(), CANCEL_REASON, idempotencyKey,
                    reservation.refundAmount(payment.getAmount())));
        } catch (PaymentGatewayException e) {
            throw new ApiException(ErrorCode.PAYMENT_GATEWAY_ERROR, e);
        }
        return result == TossPayments.CancelResult.CANCELED;
    }
}
