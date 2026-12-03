package com.curtaincall.support;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.jspecify.annotations.Nullable;

import com.curtaincall.queue.domain.Admission;
import com.curtaincall.queue.domain.QueuePosition;
import com.curtaincall.queue.domain.QueueScope;
import com.curtaincall.queue.domain.QueueStore;

/**
 * 통합 테스트의 대기열 저장소. 실제 Redis 저장소에 그대로 넘기고, 선점의 입장 확인을 한 번 멈출 수 있다(R13: 입장 확인이 DB 잠금 전인지 보기).
 * 결제 승인 뒤 반납을 한 번 예외로 끝낼 수도 있다(반납이 어떻게 실패해도 결제 응답은 그대로인지 보기).
 * 통합 테스트 기반이 테스트마다 멈춤을 푼다.
 */
public class ControllableQueueStore implements QueueStore {

    private final QueueStore delegate;
    private final AtomicReference<@Nullable Pause> nextAdmissionPause = new AtomicReference<>();
    private final AtomicReference<@Nullable RuntimeException> nextReleaseFailure = new AtomicReference<>();

    public ControllableQueueStore(QueueStore delegate) {
        this.delegate = delegate;
    }

    /** 다음 입장 확인을 Redis에 보내기 전에 멈춘다. 돌려준 값으로 멈춘 것을 기다리고 풀어 준다. */
    public Pause pauseNextAdmission() {
        Pause pause = new Pause();
        nextAdmissionPause.set(pause);
        return pause;
    }

    /** 다음 결제 뒤 반납을 Redis에 보내지 않고 failure로 끝낸다. */
    public void failNextRelease(RuntimeException failure) {
        nextReleaseFailure.set(failure);
    }

    void reset() {
        nextReleaseFailure.set(null);
        Pause pause = nextAdmissionPause.getAndSet(null);
        if (pause != null) {
            pause.resume();
        }
    }

    @Override
    public Admission admission(QueueScope scope, long userId) {
        Pause pause = nextAdmissionPause.getAndSet(null);
        if (pause != null) {
            pause.hold();
        }
        return delegate.admission(scope, userId);
    }

    @Override
    public QueuePosition enter(QueueScope scope, long userId) {
        return delegate.enter(scope, userId);
    }

    @Override
    public Optional<QueuePosition> check(QueueScope scope, long userId) {
        return delegate.check(scope, userId);
    }

    @Override
    public void leave(QueueScope scope, long userId) {
        delegate.leave(scope, userId);
    }

    @Override
    public void release(QueueScope scope, long userId) {
        RuntimeException failure = nextReleaseFailure.getAndSet(null);
        if (failure != null) {
            throw failure;
        }
        delegate.release(scope, userId);
    }

    @Override
    public void clear() {
        delegate.clear();
    }

    /** 멈춘 입장 확인. */
    public static final class Pause {

        private final CountDownLatch entered = new CountDownLatch(1);
        private final CountDownLatch released = new CountDownLatch(1);

        private void hold() {
            entered.countDown();
            try {
                if (!released.await(30, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("멈춘 입장 확인을 30초 안에 풀지 않았다");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }

        public boolean awaitEntered(Duration timeout) throws InterruptedException {
            return entered.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        }

        public void resume() {
            released.countDown();
        }
    }
}
