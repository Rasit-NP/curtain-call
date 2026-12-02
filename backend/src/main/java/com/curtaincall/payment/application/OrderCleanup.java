package com.curtaincall.payment.application;

import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.curtaincall.payment.domain.Payment;
import com.curtaincall.payment.domain.PaymentRepository;
import com.curtaincall.payment.domain.PaymentStatus;
import com.curtaincall.payment.domain.TossPayments;

/**
 * 주문 정리(spec 6.7.4, 결정 0572의 4·5번). 결제창을 열고 돌아오지 않은 주문과 승인 결과를 모른 채 끝난 주문(502, 500, 서버가 멈춤)을 닫는다.
 * 토스에서 승인된 채 남은 결제는 취소해 돈이 남지 않게 한다. 운영에서는 1분마다 돈다({@code payment.infra.OrderCleanupScheduler}, test 프로필 제외).
 *
 * <ul>
 *   <li>대상: READY인 결제 중 그 선점의 만료 시각 + 1분이 지난 것(같은 시각 포함). 만료 시각이 지난 주문의 승인은 409(또는 404)로 토스를 부르지 않으므로,
 *       정리가 닫은 주문이 나중에 승인되는 일은 없다. 1분 여유는 만료 직전에 시작한 승인이 끝나기를 기다리는 일을 줄인다.</li>
 *   <li>주문마다 한 트랜잭션: 결제 행 하나만 잠그고(다른 행은 잠그지 않는다) 다시 READY인지 본 뒤 토스에 주문 번호로 조회한다.
 *       승인돼 있으면 전액 취소하고 닫고, 아니면(승인 전, 만료, 취소됨, 없음) 그대로 닫는다. 승인이 그 행을 잡고 있으면 기다렸다가 SUCCEEDED를 보고 건너뛴다.</li>
 *   <li>조회·취소의 결과를 모르거나 취소가 거절되면 READY로 두고 다음 번에 다시 한다. 거절이면 거절 횟수를 남겨 다음 번에는 새 토스 멱등 키로 보낸다(결정 0582).
 *       한 주문이 실패해도 다른 주문은 정리한다.</li>
 *   <li>선점·좌석·예매는 바꾸지 않고 좌석 알림도 보내지 않는다. 선점 만료로 상태를 바꾸는 스케줄러가 아니다(R3).</li>
 * </ul>
 */
@Service
public class OrderCleanup {

    private static final Logger log = LoggerFactory.getLogger(OrderCleanup.class);

    /** 선점 만료 뒤 기다리는 시간. */
    static final Duration GRACE = Duration.ofMinutes(1);
    /** 토스 결제 취소의 사유({@code cancelReason}). */
    static final String CANCEL_REASON = "주문 정리";

    private final Clock clock;
    private final PaymentRepository paymentRepository;
    private final TossPayments tossPayments;
    private final TransactionTemplate transaction;

    public OrderCleanup(Clock clock, PaymentRepository paymentRepository, TossPayments tossPayments, PlatformTransactionManager transactionManager) {
        this.clock = clock;
        this.paymentRepository = paymentRepository;
        this.tossPayments = tossPayments;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    /** 한 번 정리한다. 닫은 주문 수를 돌려준다. */
    public int run() {
        List<Long> candidates = paymentRepository.findReadyIdsWithHoldExpiredAtOrBefore(clock.instant().minus(GRACE));
        int closed = 0;
        for (long paymentId : candidates) {
            try {
                if (Boolean.TRUE.equals(transaction.execute(status -> closeIfReady(paymentId)))) {
                    closed++;
                }
            } catch (RuntimeException e) {
                // 결과를 모름(토스 5xx·시간 초과 등)이나 예상하지 못한 오류. READY로 남아 다음 번에 다시 한다.
                log.warn("주문 정리 실패(결제 {}), 다음 번에 다시 한다: {}", paymentId, e.getMessage());
            }
        }
        if (closed > 0) {
            log.info("주문 정리: 대상 {}건 중 {}건을 닫았다", candidates.size(), closed);
        }
        return closed;
    }

    /** 결제 행을 잠그고 다시 READY인지 본 뒤 닫는다. 닫았으면 true, 건너뛰거나 취소가 거절돼 READY로 두면 false. */
    private boolean closeIfReady(long paymentId) {
        Payment payment = paymentRepository.lockById(paymentId).orElse(null);
        if (payment == null || payment.getStatus() != PaymentStatus.READY) {
            return false;
        }
        String orderId = payment.getOrderId();
        if (orderId == null) {
            throw new IllegalStateException("주문 번호가 없는 READY 결제다: " + paymentId);
        }
        Optional<TossPayments.Approval> approval = tossPayments.findApproval(orderId);
        if (approval.isPresent()) {
            TossPayments.CancelResult result = tossPayments.cancel(
                    new TossPayments.CancelRequest(approval.get().paymentKey(), CANCEL_REASON, payment.cancelIdempotencyKey()));
            if (result == TossPayments.CancelResult.DECLINED) {
                payment.recordCancelDecline();
                log.warn("주문 정리: 토스가 결제 취소를 거절했다(결제 {}). 다음 번에 새 토스 멱등 키로 다시 한다", paymentId);
                return false;
            }
        }
        payment.close();
        return true;
    }
}
