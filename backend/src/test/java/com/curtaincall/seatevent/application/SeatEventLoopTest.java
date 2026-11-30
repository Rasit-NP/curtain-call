package com.curtaincall.seatevent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.support.MutableClock;

/**
 * 좌석 알림 스레드(SeatEventLoop)의 연결 등록. 판정 자체는 SeatEventHubTest가 본다.
 */
class SeatEventLoopTest {

    private static final Instant STARTS_AT = MutableClock.DEFAULT_INSTANT.plus(Duration.ofDays(1));

    private final CountDownLatch loadEntered = new CountDownLatch(1);
    private final CountDownLatch releaseLoad = new CountDownLatch(1);
    private SeatEventLoop loop;

    @AfterEach
    void tearDown() {
        releaseLoad.countDown();
        if (loop != null) {
            loop.destroy();
        }
    }

    @Test
    @DisplayName("요청 스레드가 연결 등록을 기다리다 시간 초과로 끝나면, 뒤늦게 끝난 등록은 빼서 연결 수 한도를 차지하지 않는다")
    void lateRegistrationAfterTimeoutIsRemoved() throws Exception {
        loop = new SeatEventLoop(new MutableClock(), new SlowReader(), 1, Duration.ofMillis(100));

        assertThatThrownBy(() -> loop.connect(1, new SilentSink())).isInstanceOf(IllegalStateException.class);
        assertThat(loadEntered.await(5, TimeUnit.SECONDS)).as("등록이 좌석을 읽는 중에 시간 초과가 났다").isTrue();
        releaseLoad.countDown();

        assertThat(loop.connectionCount()).isZero();
    }

    /** 처음 읽기를 풀어 줄 때까지 멈춘다(좌석 알림 스레드가 밀린 상황). */
    private final class SlowReader implements SeatStateReader {

        @Override
        public Optional<Snapshot> load(long performanceId, Instant now) {
            loadEntered.countDown();
            try {
                releaseLoad.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
            return Optional.of(new Snapshot(STARTS_AT, List.of()));
        }

        @Override
        public List<SeatState> read(long performanceId, Collection<Long> seatIds, Instant now) {
            return List.of();
        }
    }

    private static final class SilentSink implements SeatEventSink {

        @Override
        public boolean send(String frame) {
            return true;
        }

        @Override
        public void close() {
        }
    }
}
