package com.curtaincall.payment.infra;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import com.curtaincall.payment.domain.PaymentGatewayException;
import com.curtaincall.payment.domain.TossPayments;

/**
 * 가짜 토스(spec 6.7.2, 결정 0573). 토스를 부르지 않고 백엔드 안에서 토스의 승인·결제 취소·조회를 흉내 낸다. prod가 아닌 프로필(local, e2e, test)에서 쓴다.
 * 화면에는 결제 준비 응답의 {@code gateway}가 {@link Gateway#FAKE}라 진짜 결제창 대신 가짜 결제창이 뜬다.
 *
 * <ul>
 *   <li>기본 동작: 승인은 어떤 결제 키든 요청 금액으로 승인하고, 결제 취소는 승인하며, 조회는 이 흉내가 승인하고 취소하지 않은 주문이면 그 결제, 아니면 없다.
 *       결제 키를 검사하지 않으므로 가짜 결제창을 거치지 않은 요청(k6, 통합 테스트)도 승인된다. local·e2e에서는 아래 조작을 부르는 코드가 없으므로 언제나 이 동작이다.</li>
 *   <li>토스의 멱등 동작: 같은 토스 멱등 키의 두 번째 호출은 다시 처리하지 않고 처음 결과를 준다({@link Calls#processedCount()}는 새로 처리한 호출만 센다).
 *       토스는 키를 15일 동안 기억하지만, 이 흉내는 초기화({@link #reset})할 때까지 기억한다.</li>
 *   <li>일부 취소(결정 0662의 6번, 설계 메모 0670): 결제(결제 키)마다 승인한 금액·남은 금액·일부 취소 가능 여부를 두고 토스 문서대로 판정한다. 금액이 없으면 남은 금액 전부,
 *       있으면 그만큼 취소한다. 남은 금액보다 크면 거절(NOT_CANCELABLE_AMOUNT), 남은 금액이 0이면 이미 취소된 결제(토스 구현처럼 취소로 돌려준다),
 *       일부 취소가 안 되는 결제의 일부 취소는 거절(NOT_ALLOWED_PARTIAL_REFUND)이다. 처리한 취소마다 토스의 답({@link CancelOutcome})을 남긴다.
 *       승인 응답의 일부 취소 가능 여부는 기본 true이고 {@link #setPartialCancelable}로 주문마다 정한다.
 *       이 흉내가 승인하지 않은 결제(다시 시작하기 전에 승인한 결제 등)는 엄격 모드({@link #strictPayments}, 통합 테스트)면 예외(500)로 끝내고,
 *       아니면(local·e2e) 지금처럼 취소를 승인하고 그 결제를 '처음 본 결제'로 기억한다(남은 금액을 모르므로 넘는지는 판정하지 않는다).</li>
 *   <li>테스트 조작({@link Calls}): 승인({@link #confirms()}), 결제 취소({@link #cancels()}), 조회({@link #lookups()})마다 따로
 *       다음 호출 거절, 결과 모름(토스에서는 처리됨·처리 안 됨), 우리 쪽 예외, 멈추기, 호출 횟수, 받은 요청. 조회 결과는 {@link #setApproval}로 정한다.
 *       통합 테스트는 컨텍스트를 공유하므로 매 테스트 전에 {@link #reset}한다.</li>
 * </ul>
 *
 * <p>여러 요청 스레드가 함께 부르므로 상태는 동시성 컬렉션과 원자적 값으로 둔다. JVM 안의 락으로 결제·취소의 동시성을 보장하는 것이 아니다(그것은 DB 잠금이 한다).
 * 지금 모의 결제·모의 환불(결정 0372의 FakeGateway)의 조작을 옮겼다.
 */
@Component
@Profile("!prod")
public class FakeTossPayments implements TossPayments {

    /** 멈춘 호출을 풀어 주지 않은 채 테스트가 끝나도 요청 스레드가 영원히 남지 않게 하는 상한. 넘으면 그 요청은 500으로 끝난다. */
    static final Duration MAX_PAUSE = Duration.ofSeconds(30);

    private final Calls<ConfirmRequest> confirms = new Calls<>("가짜 토스 승인");
    private final Calls<CancelRequest> cancels = new Calls<>("가짜 토스 결제 취소");
    private final Calls<String> lookups = new Calls<>("가짜 토스 조회");
    /** 토스 멱등 키 → 처음 처리한 결과(승인). */
    private final Map<String, ConfirmResult> confirmResults = new ConcurrentHashMap<>();
    /** 토스 멱등 키 → 처음 처리한 결과(결제 취소). */
    private final Map<String, CancelResult> cancelResults = new ConcurrentHashMap<>();
    /** 주문 번호 → 이 흉내가 승인하고 아직 취소하지 않은 결제. */
    private final Map<String, Approval> approvals = new ConcurrentHashMap<>();
    /** 테스트가 정한 조회 결과(주문 번호 → 승인돼 있는 결제 또는 없음). 정한 주문은 위 승인보다 이것이 먼저다. */
    private final Map<String, Optional<Approval>> specifiedLookups = new ConcurrentHashMap<>();
    /** 결제 키 → 이 흉내가 승인한(또는 처음 본) 결제의 금액 상태. */
    private final Map<String, Ledger> ledgers = new ConcurrentHashMap<>();
    /** 테스트가 정한 승인 응답의 일부 취소 가능 여부(주문 번호 → 값, 빈 값은 '응답에 없음'). 정하지 않은 주문은 true. */
    private final Map<String, Optional<Boolean>> specifiedPartialCancelable = new ConcurrentHashMap<>();
    /** 처리한 결제 취소마다 토스의 답(부른 순서, 같은 토스 멱등 키로 되풀이한 호출은 빼고). */
    private final List<CancelOutcome> cancelOutcomes = new CopyOnWriteArrayList<>();
    /** 엄격 모드: 이 흉내가 승인하지 않은 결제의 취소를 예외로 끝낸다. */
    private final AtomicBoolean strict = new AtomicBoolean();

    @Override
    public Checkout checkout() {
        return new Checkout(Gateway.FAKE, null);
    }

    @Override
    public ConfirmResult confirm(ConfirmRequest request) {
        Taken taken = confirms.enter(request);
        taken.throwIfNotReached();
        ConfirmResult result = confirmResults.computeIfAbsent(request.idempotencyKey(), key -> {
            confirms.processed.incrementAndGet();
            if (taken.decline()) {
                return ConfirmResult.DECLINED;
            }
            approvals.put(request.orderId(), new Approval(request.paymentKey(), request.amount()));
            Boolean partialCancelable = specifiedPartialCancelable.getOrDefault(request.orderId(), Optional.of(true)).orElse(null);
            ledgers.put(request.paymentKey(), Ledger.approved(request.amount(), !Boolean.FALSE.equals(partialCancelable)));
            return ConfirmResult.approved(partialCancelable);
        });
        taken.throwIfResponseLost();
        return result;
    }

    @Override
    public CancelResult cancel(CancelRequest request) {
        Taken taken = cancels.enter(request);
        taken.throwIfNotReached();
        CancelResult result = cancelResults.computeIfAbsent(request.idempotencyKey(), key -> {
            cancels.processed.incrementAndGet();
            CancelOutcome outcome = taken.decline() ? CancelOutcome.declined(request.idempotencyKey(), "TEST_DECLINE") : settle(request);
            cancelOutcomes.add(outcome);
            if (!outcome.canceled()) {
                return CancelResult.DECLINED;
            }
            if ("CANCELED".equals(outcome.code()) || ALREADY_CANCELED.equals(outcome.code())) {
                approvals.values().removeIf(approval -> approval.paymentKey().equals(request.paymentKey()));
            }
            return CancelResult.CANCELED;
        });
        taken.throwIfResponseLost();
        return result;
    }

    /**
     * 토스처럼 결제 취소 하나를 판정하고 남은 금액을 줄인다(설계 메모 0670의 표). 같은 결제의 취소가 겹쳐도 결제마다 원자적으로 바꾼다(흉내의 상태를 지키는 것이지 서비스의 동시성을 보장하는 것이 아니다).
     *
     * @throws IllegalStateException 엄격 모드에서 이 흉내가 승인하지 않은 결제
     */
    private CancelOutcome settle(CancelRequest request) {
        Long amount = request.cancelAmount();
        if (strict.get() && !ledgers.containsKey(request.paymentKey())) {
            throw new IllegalStateException("가짜 토스가 승인하지 않은 결제의 취소다(엄격 모드): " + request.idempotencyKey());
        }
        String[] code = new String[1];
        Ledger after = ledgers.compute(request.paymentKey(), (key, ledger) -> {
            Ledger current = ledger == null ? Ledger.unknown() : ledger;
            code[0] = current.judge(amount);
            return code[0] == null ? current.cancel(amount) : current;
        });
        if (code[0] == null) {
            return new CancelOutcome(request.idempotencyKey(), after.status(), true, after.balance());
        }
        if (code[0].equals(ALREADY_CANCELED)) {
            return new CancelOutcome(request.idempotencyKey(), code[0], true, after.balance());
        }
        return CancelOutcome.declined(request.idempotencyKey(), code[0]);
    }

    @Override
    public Optional<Approval> findApproval(String orderId) {
        Taken taken = lookups.enter(orderId);
        taken.throwIfNotReached();
        Optional<Approval> result = specifiedLookups.getOrDefault(orderId, Optional.ofNullable(approvals.get(orderId)));
        taken.throwIfResponseLost();
        return result;
    }

    /** 테스트: 승인 호출의 조작과 기록. */
    public Calls<ConfirmRequest> confirms() {
        return confirms;
    }

    /** 테스트: 결제 취소 호출의 조작과 기록. */
    public Calls<CancelRequest> cancels() {
        return cancels;
    }

    /** 테스트: 조회 호출의 조작과 기록(받은 요청은 주문 번호). 거절 지정은 쓰지 않는다. */
    public Calls<String> lookups() {
        return lookups;
    }

    /**
     * 테스트: 그 주문을 승인할 때 응답에 담을 일부 취소 가능 여부를 정한다(결정 0662의 1번). null이면 응답에 없다(나눠 선물할 수 있다고 보지만 흉내는 일부 취소를 받는다).
     * 정하지 않은 주문은 true다.
     */
    public void setPartialCancelable(String orderId, @Nullable Boolean partialCancelable) {
        specifiedPartialCancelable.put(orderId, Optional.ofNullable(partialCancelable));
    }

    /** 테스트: 결제 키의 남은 금액(토스의 balanceAmount). 이 흉내가 모르는 결제거나 처음 본 결제(금액을 모름)면 null. */
    public @Nullable Long balance(String paymentKey) {
        Ledger ledger = ledgers.get(paymentKey);
        return ledger == null ? null : ledger.balance();
    }

    /** 테스트: 처리한 결제 취소마다 토스의 답(부른 순서). 같은 토스 멱등 키로 되풀이한 호출과 토스에 닿지 못한 호출은 없다. */
    public List<CancelOutcome> cancelOutcomes() {
        return List.copyOf(cancelOutcomes);
    }

    /** 테스트(통합 테스트의 공용 초기화): 이 흉내가 승인하지 않은 결제의 취소를 예외(500)로 끝낸다. 판정 없이 통과하는 취소를 막는다(설계 메모 0670). */
    public void strictPayments(boolean enabled) {
        strict.set(enabled);
    }

    /**
     * 테스트: 그 주문 번호의 조회 결과를 정한다(주문 정리, spec 6.7.4). 승인돼 있는 결제 또는 없음(승인 전, 만료, 취소됨, 없음).
     * 승인돼 있는 결제로 정하면 토스에 그 결제가 있다는 뜻이므로, 이 흉내가 모르던 결제 키면 그 금액으로 승인한 결제로 기억한다(취소를 판정할 수 있게, 설계 메모 0670).
     */
    public void setApproval(String orderId, Optional<Approval> approval) {
        specifiedLookups.put(orderId, approval);
        approval.ifPresent(found -> ledgers.putIfAbsent(found.paymentKey(), Ledger.approved(found.totalAmount(), true)));
    }

    /**
     * 테스트: 세 호출의 호출 횟수·받은 요청·지정과 처리한 취소의 기록만 지운다. 멈춘 호출이 있으면 푼다. 토스 쪽 상태(승인한 결제, 남은 금액, 멱등 기록)는 그대로다.
     * 테스트 안에서 준비(결제)를 마친 뒤 확인할 호출만 세려고 부른다. 준비한 결제를 그대로 취소할 수 있다(엄격 모드에서도).
     */
    public void clearCalls() {
        confirms.reset();
        cancels.reset();
        lookups.reset();
        cancelOutcomes.clear();
    }

    /**
     * 테스트: {@link #clearCalls}에 더해 이 흉내의 결제(남은 금액 포함)와 멱등 기록, 정한 조회 결과·일부 취소 가능 여부를 지운다(새 토스). 엄격 모드는 그대로다.
     * 이미 들어와 멈춘 호출은 들어올 때 가져간 지정대로 끝난다.
     */
    public void reset() {
        clearCalls();
        confirmResults.clear();
        cancelResults.clear();
        approvals.clear();
        specifiedLookups.clear();
        ledgers.clear();
        specifiedPartialCancelable.clear();
    }

    private static final String ALREADY_CANCELED = "ALREADY_CANCELED_PAYMENT";

    /**
     * 처리한 결제 취소 하나에 토스가 한 답.
     *
     * @param code 취소됨이면 응답 상태(CANCELED·PARTIAL_CANCELED), 아니면 토스 오류 코드(ALREADY_CANCELED_PAYMENT, NOT_CANCELABLE_AMOUNT, NOT_ALLOWED_PARTIAL_REFUND,
     *     테스트가 지정한 거절은 TEST_DECLINE)
     * @param canceled 서비스가 받는 결과가 취소됨인지(ALREADY_CANCELED_PAYMENT도 취소됨, 결정 0662의 4번)
     * @param balanceAfter 처리한 뒤의 남은 금액. 거절이거나 처음 본 결제(금액을 모름)면 null
     */
    public record CancelOutcome(String idempotencyKey, String code, boolean canceled, @Nullable Long balanceAfter) {

        static CancelOutcome declined(String idempotencyKey, String code) {
            return new CancelOutcome(idempotencyKey, code, false, null);
        }
    }

    /**
     * 결제 하나의 금액 상태. 처음 본 결제는 승인 금액을 몰라 남은 금액이 null이고 넘는지 판정하지 않는다(엄격 모드가 아닐 때만 생긴다).
     *
     * @param balance 남은 금액(토스의 balanceAmount)
     * @param fullyCanceled 처음 본 결제를 전액 취소했는지
     */
    private record Ledger(@Nullable Long total, @Nullable Long balance, boolean partialCancelable, boolean fullyCanceled) {

        static Ledger approved(long amount, boolean partialCancelable) {
            return new Ledger(amount, amount, partialCancelable, false);
        }

        static Ledger unknown() {
            return new Ledger(null, null, true, false);
        }

        /** 토스라면 거절할 이유(오류 코드). 받아들이면 null. 남은 금액이 0이면 ALREADY_CANCELED_PAYMENT다. 1 미만의 금액은 요청({@link CancelRequest})이 만들지 못한다. */
        @Nullable String judge(@Nullable Long amount) {
            if (balance == null) {
                return fullyCanceled ? ALREADY_CANCELED : null;
            }
            if (balance == 0) {
                return ALREADY_CANCELED;
            }
            if (amount == null) {
                return null;
            }
            if (amount > balance) {
                return "NOT_CANCELABLE_AMOUNT";
            }
            if (!partialCancelable && amount < Objects.requireNonNull(total)) {
                return "NOT_ALLOWED_PARTIAL_REFUND";
            }
            return null;
        }

        Ledger cancel(@Nullable Long amount) {
            if (balance == null) {
                return new Ledger(null, null, partialCancelable, amount == null);
            }
            return new Ledger(total, amount == null ? 0 : balance - amount, partialCancelable, false);
        }

        String status() {
            if (balance == null) {
                return fullyCanceled ? "CANCELED" : "PARTIAL_CANCELED";
            }
            return balance == 0 ? "CANCELED" : "PARTIAL_CANCELED";
        }
    }

    /** 결과 모름의 두 갈래(결정 0573). */
    private enum Unknown {
        /** 토스에서는 처리했는데 응답만 받지 못함. */
        AFTER_PROCESSING,
        /** 토스에 닿지 못해 처리되지 않음. */
        BEFORE_PROCESSING
    }

    /** 호출 하나가 들어올 때 가져간 지정. */
    private record Taken(String name, boolean decline, @Nullable Unknown unknown, boolean fail) {

        void throwIfNotReached() {
            if (unknown == Unknown.BEFORE_PROCESSING) {
                throw new PaymentGatewayException(name + ": 결과 모름(테스트가 지정함, 토스에서 처리 안 됨)");
            }
        }

        void throwIfResponseLost() {
            if (unknown == Unknown.AFTER_PROCESSING) {
                throw new PaymentGatewayException(name + ": 결과 모름(테스트가 지정함, 토스에서는 처리됨)");
            }
            if (fail) {
                throw new IllegalStateException(name + " 뒤 우리 쪽 실패(테스트가 지정한 예상하지 못한 오류)");
            }
        }
    }

    /**
     * 한 종류의 호출(승인, 결제 취소, 조회)의 테스트 조작과 기록. "다음 호출"은 지정한 뒤 처음 들어오는 호출 하나다.
     *
     * @param <Q> 받은 요청의 타입
     */
    public static final class Calls<Q> {

        private final String name;
        private final AtomicInteger calls = new AtomicInteger();
        private final AtomicInteger processed = new AtomicInteger();
        private final List<Q> requests = new CopyOnWriteArrayList<>();
        private final AtomicBoolean declineNext = new AtomicBoolean();
        private final AtomicReference<@Nullable Unknown> unknownNext = new AtomicReference<>();
        private final AtomicBoolean failNext = new AtomicBoolean();
        private final AtomicReference<@Nullable Pause> pauseNext = new AtomicReference<>();
        private final Set<Pause> issued = ConcurrentHashMap.newKeySet();

        private Calls(String name) {
            this.name = name;
        }

        /** 호출 하나가 들어온다: 세고, 요청을 남기고, 지정을 가져가고, 멈추기가 있으면 풀릴 때까지 기다린다. */
        private Taken enter(Q request) {
            calls.incrementAndGet();
            requests.add(request);
            Taken taken = new Taken(name, declineNext.getAndSet(false), unknownNext.getAndSet(null), failNext.getAndSet(false));
            Pause pause = pauseNext.getAndSet(null);
            if (pause != null) {
                pause.block(name);
            }
            return taken;
        }

        /** 테스트: 다음 호출을 토스 거절로 끝낸다(승인은 402 PAYMENT_FAILED, 결제 취소는 402 REFUND_FAILED). 같은 토스 멱등 키로 다시 보낸 호출에는 걸리지 않는다. */
        public void declineNext() {
            declineNext.set(true);
        }

        /**
         * 테스트: 다음 호출의 결과를 '모름'으로 끝낸다(토스 5xx·시간 초과, 502 PAYMENT_GATEWAY_ERROR).
         *
         * @param tossProcessed true면 토스에서는 처리됐는데 응답만 받지 못함, false면 토스에서도 처리 안 됨
         */
        public void unknownNext(boolean tossProcessed) {
            unknownNext.set(tossProcessed ? Unknown.AFTER_PROCESSING : Unknown.BEFORE_PROCESSING);
        }

        /**
         * 테스트: 다음 호출을 토스가 처리한 뒤 우리 쪽 예상하지 못한 오류(예외)로 끝낸다(500, 트랜잭션이 되돌려져 저장하지 않음, spec 6.7.1).
         * 멈추기와 함께 지정하면 풀린 뒤에 던진다.
         */
        public void failNext() {
            failNext.set(true);
        }

        /** 테스트: 다음 호출 하나를 돌려준 {@link Pause}가 풀릴 때까지 멈춘다. 멈춘 동안 요청은 잠금을 쥐고 있다. */
        public Pause pauseNext() {
            Pause pause = new Pause();
            issued.add(pause);
            pauseNext.set(pause);
            return pause;
        }

        /** 테스트: 마지막 초기화 뒤 부른 횟수. "토스를 부르지 않는다"(spec 6.7, 6.13)를 이것으로 검증한다. */
        public int callCount() {
            return calls.get();
        }

        /** 테스트: 마지막 초기화 뒤 토스가 새로 처리한 호출의 수(같은 토스 멱등 키로 다시 보낸 호출과 토스에 닿지 못한 호출은 빼고). "두 번 승인·취소되지 않는다"를 본다. */
        public int processedCount() {
            return processed.get();
        }

        /** 테스트: 마지막 초기화 뒤 받은 요청(부른 순서). */
        public List<Q> requests() {
            return List.copyOf(requests);
        }

        private void reset() {
            calls.set(0);
            processed.set(0);
            requests.clear();
            declineNext.set(false);
            unknownNext.set(null);
            failNext.set(false);
            pauseNext.set(null);
            issued.forEach(Pause::resume);
            issued.clear();
        }
    }

    /** 멈춘 호출 하나. 호출이 들어왔는지 기다릴 수 있고, 풀어 줄 수 있다. */
    public static final class Pause {

        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch resumed = new CountDownLatch(1);

        private Pause() {
        }

        /** 호출이 멈춘 지점에 들어올 때까지 기다린다. 들어왔으면 true. */
        public boolean awaitEntered(Duration timeout) throws InterruptedException {
            return entered.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        /** 멈춘 호출을 풀어 준다(들어오기 전에 부르면 들어오자마자 지나간다). */
        public void resume() {
            resumed.countDown();
        }

        private void block(String name) {
            entered.countDown();
            try {
                if (!resumed.await(MAX_PAUSE.toMillis(), TimeUnit.MILLISECONDS)) {
                    throw new IllegalStateException(name + "가 " + MAX_PAUSE + " 안에 풀리지 않았다");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(name + "를 기다리다 중단됐다", e);
            }
        }
    }
}
