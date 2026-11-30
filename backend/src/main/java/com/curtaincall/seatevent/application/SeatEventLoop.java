package com.curtaincall.seatevent.application;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import com.curtaincall.seatevent.domain.SeatChange;

/**
 * {@link SeatEventHub}를 스레드 하나(seat-events)에서만 돌린다(결정 0450). 요청 스레드(연결), LISTEN 스레드(좌석 변경 알림), 연결이 닫힐 때의 콜백이
 * 모두 이 스레드에 일을 넘기므로 허브의 상태에는 잠금이 필요 없고, 알림과 연결 등록이 한 줄로 처리된다.
 *
 * <ul>
 *   <li>연결 등록({@link #connect})은 등록이 끝날 때까지 기다린다. 그래서 응답 헤더가 나가 화면이 공연 상세(6.3)를 읽기 전에 이 공연의 알림을 이미 받고 있다
 *       (그 사이의 변경을 놓치지 않는다, spec 2.4).</li>
 *   <li>예약(모은 알림, 만료, 시작, 주석 줄): 일을 할 때마다 {@link SeatEventHub#nextDue()}를 보고 그 시각에 깨어나도록 다시 건다. 기다릴 시간은 주입한 Clock으로 잰다.
 *       깨어나면 허브가 Clock으로 다시 판정하므로 조금 일찍 깨어나도 할 일이 아니면 다시 건다.</li>
 *   <li>테스트는 Clock을 옮긴 뒤 {@link #runDue()}로 지금까지 할 일을 바로 돌린다.</li>
 *   <li>서버가 멈출 때({@link #stop()}) 모든 알림 연결을 닫는다. 웹 서버의 정상 종료(graceful shutdown)보다 먼저 멈추도록 가장 높은 단계(phase)에 둔다.
 *       닫지 않으면 열린 알림 연결이 정상 종료를 시간 제한까지 붙잡는다.</li>
 * </ul>
 */
@Component
public class SeatEventLoop implements SmartLifecycle, DisposableBean {

    private static final Logger log = LoggerFactory.getLogger(SeatEventLoop.class);

    /** 요청 스레드가 이 스레드의 일을 기다리는 상한. 넘으면 그 요청은 500이다. */
    static final Duration CALL_TIMEOUT = Duration.ofSeconds(10);
    /** 깨어날 시각이 이미 지났어도 이만큼은 쉰다(허브가 바로 다음 할 일을 지우지 못하는 결함이 있어도 스레드를 혹사하지 않게). */
    private static final long MIN_WAKEUP_NANOS = TimeUnit.MILLISECONDS.toNanos(1);
    /** 다음 할 일이 멀어도 이만큼마다 깨어나 다시 판정한다(시스템 시계가 바뀌어도 늦지 않게). */
    private static final long MAX_WAKEUP_NANOS = TimeUnit.MINUTES.toNanos(1);

    private final Clock clock;
    private final SeatEventHub hub;
    private final ScheduledExecutorService executor;
    private final Duration callTimeout;
    /** 이 스레드에서만 읽고 쓴다. */
    private @Nullable ScheduledFuture<?> wakeup;
    private @Nullable Instant wakeupAt;
    private volatile boolean running;
    private volatile boolean stopped;

    @Autowired
    public SeatEventLoop(Clock clock, SeatStateReader reader,
            @Value("${curtaincall.seat-events.max-connections:1000}") int maxConnections) {
        this(clock, reader, maxConnections, CALL_TIMEOUT);
    }

    /** 테스트가 기다리는 상한을 줄여 시간 초과를 만든다. */
    SeatEventLoop(Clock clock, SeatStateReader reader, int maxConnections, Duration callTimeout) {
        this.callTimeout = callTimeout;
        this.clock = clock;
        this.hub = new SeatEventHub(clock, reader, maxConnections);
        this.executor = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "seat-events");
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * 연결을 등록하고 {@code : connected}를 보낸다. 등록이 끝날 때까지 기다리고, 허브의 거절(409, 503 등)은 그대로 던진다.
     * 서버가 멈추는 중이면 등록하지 않고 연결을 바로 닫는다(화면이 다시 연결한다).
     *
     * @return 연결이 닫혔을 때 부를 일(허브에서 연결을 뺀다). 여러 번 불러도 된다.
     */
    public Runnable connect(long performanceId, SeatEventSink sink) {
        if (stopped) {
            sink.close();
            return () -> {
            };
        }
        // 등록한 연결을 따로 남긴다. 시간 초과로 Future를 취소하면 실행 중이던 등록도 상태가 '취소됨'이 되어 결과를 꺼낼 수 없기 때문이다.
        AtomicReference<SeatEventHub.@Nullable Connection> registered = new AtomicReference<>();
        Future<SeatEventHub.Connection> registration = submit(() -> {
            SeatEventHub.Connection added = hub.connect(performanceId, sink);
            registered.set(added);
            return added;
        });
        SeatEventHub.Connection connection;
        try {
            connection = await(registration);
        } catch (IllegalStateException ex) {
            // 기다리다 그만둔(시간 초과) 등록이 뒤늦게 끝났으면 그 연결을 뺀다. 응답하지 못한 연결이 한도를 차지하지 않게 한다.
            // 이 일은 같은 스레드에서 등록 뒤에 돌므로, 등록이 끝났다면 이미 남겨져 있다.
            execute(() -> {
                SeatEventHub.Connection late = registered.get();
                if (late != null) {
                    hub.disconnect(late);
                }
            });
            throw ex;
        }
        return () -> execute(() -> hub.disconnect(connection));
    }

    /** LISTEN으로 받은 좌석 변경 알림(커밋된 순서). 기다리지 않는다. */
    public void seatsChanged(List<SeatChange> changes) {
        execute(() -> hub.seatsChanged(changes));
    }

    /** LISTEN 연결을 (다시) 붙였다. 알림을 받는 공연의 모든 좌석을 다시 읽어 보낸다. 기다리지 않는다. */
    public void resyncAll() {
        execute(hub::resyncAll);
    }

    /** 지금 시각까지 할 일을 돌리고 끝날 때까지 기다린다. Clock을 옮긴 테스트가 부른다. */
    public void runDue() {
        call(() -> {
            hub.runDue();
            return null;
        });
    }

    /** 모든 연결을 닫고 상태를 지운다. 끝날 때까지 기다린다. */
    public void closeAll() {
        call(() -> {
            hub.closeAll();
            return null;
        });
    }

    /** 지금 열린 좌석 알림 연결 수. 이 스레드에 넘긴 일이 모두 끝난 뒤의 값이다. */
    public int connectionCount() {
        return call(hub::connectionCount);
    }

    @Override
    public void start() {
        stopped = false;
        running = true;
    }

    @Override
    public void stop() {
        stopped = true;
        try {
            closeAll();
        } catch (RuntimeException ex) {
            log.warn("좌석 알림 연결을 닫지 못했다", ex);
        }
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return SmartLifecycle.DEFAULT_PHASE;
    }

    @Override
    public void destroy() {
        executor.shutdownNow();
    }

    private void execute(Runnable task) {
        try {
            executor.execute(() -> runAndRearm(task));
        } catch (RejectedExecutionException ex) {
            log.debug("좌석 알림 스레드가 멈춰 일을 버린다", ex);
        }
    }

    private <T> T call(Callable<T> task) {
        return await(submit(task));
    }

    private <T> Future<T> submit(Callable<T> task) {
        try {
            return executor.submit(() -> {
                try {
                    return task.call();
                } finally {
                    rearm();
                }
            });
        } catch (RejectedExecutionException ex) {
            throw new IllegalStateException("좌석 알림 스레드가 멈췄다", ex);
        }
    }

    private <T> T await(Future<T> future) {
        try {
            return future.get(callTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException("좌석 알림 스레드의 일이 실패했다", ex.getCause());
        } catch (TimeoutException ex) {
            future.cancel(false);
            throw new IllegalStateException("좌석 알림 스레드가 " + callTimeout + " 안에 답하지 않았다", ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("좌석 알림 스레드를 기다리다 중단됐다", ex);
        }
    }

    private void runAndRearm(Runnable task) {
        try {
            task.run();
        } catch (RuntimeException ex) {
            log.error("좌석 알림 처리 중 예상하지 못한 오류", ex);
        } finally {
            rearm();
        }
    }

    /** 다음 할 일 시각에 깨어나도록 다시 건다. 이 스레드에서만 부른다. */
    private void rearm() {
        Optional<Instant> next = hub.nextDue();
        if (next.isPresent() && next.get().equals(wakeupAt) && wakeup != null && !wakeup.isDone()) {
            return;
        }
        if (wakeup != null) {
            wakeup.cancel(false);
        }
        wakeup = null;
        wakeupAt = null;
        if (next.isEmpty()) {
            return;
        }
        Duration untilDue = Duration.between(clock.instant(), next.get());
        long delay;
        if (untilDue.isNegative()) {
            delay = MIN_WAKEUP_NANOS;
        } else if (untilDue.compareTo(Duration.ofNanos(MAX_WAKEUP_NANOS)) > 0) {
            delay = MAX_WAKEUP_NANOS;
        } else {
            delay = Math.max(MIN_WAKEUP_NANOS, untilDue.toNanos());
        }
        try {
            wakeup = executor.schedule(() -> runAndRearm(hub::runDue), delay, TimeUnit.NANOSECONDS);
            wakeupAt = next.get();
        } catch (RejectedExecutionException ex) {
            log.debug("좌석 알림 스레드가 멈춰 예약을 걸지 않는다", ex);
        }
    }
}
