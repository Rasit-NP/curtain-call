package com.curtaincall.queue.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.Venue;
import com.curtaincall.performance.domain.Work;
import com.curtaincall.queue.domain.Admission;
import com.curtaincall.queue.domain.QueuePosition;
import com.curtaincall.queue.domain.QueueScope;
import com.curtaincall.queue.domain.QueueStore;

/**
 * 결제 승인 뒤 반납(spec 2.3, 6.7)은 결제가 커밋된 뒤 불리므로 어떤 예외도 넘기지 않는다(결정 0632의 5번).
 * Redis 저장소의 예외는 통합 테스트(AdmissionHoldApiTest)가 보고, 여기서는 저장소에 가기 전(반납할 범위를 만들 때)의 예외를 본다.
 */
class QueueServiceTest {

    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-20T09:00:00Z"), ZoneOffset.UTC);

    @Test
    @DisplayName("R12: 결제 뒤 반납할 범위를 만들다 예외가 나도(공연의 작품을 읽지 못함) 넘기지 않고 저장소를 부르지 않는다")
    void releaseAfterPaymentSwallowsScopeFailure() {
        RecordingStore store = new RecordingStore();
        QueueService service = new QueueService(CLOCK, null, store);
        Performance broken = new Performance(new Work("반납 작품", null), new Venue("반납홀"), Instant.parse("2026-12-20T10:00:00Z"), 30000) {
            @Override
            public Long getId() {
                return 7L;
            }

            @Override
            public Work getWork() {
                throw new IllegalStateException("작품을 읽지 못함");
            }
        };

        assertThatCode(() -> service.releaseAfterPayment(1L, broken)).doesNotThrowAnyException();
        assertThat(store.released).isEmpty();
    }

    /** 반납만 기록하는 저장소. 다른 동작은 이 테스트에서 부르지 않는다. */
    private static final class RecordingStore implements QueueStore {

        private final List<Long> released = new ArrayList<>();

        @Override
        public Admission admission(QueueScope scope, long userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public QueuePosition enter(QueueScope scope, long userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public Optional<QueuePosition> check(QueueScope scope, long userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void leave(QueueScope scope, long userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void release(QueueScope scope, long userId) {
            released.add(userId);
        }

        @Override
        public void clear() {
            throw new UnsupportedOperationException();
        }
    }
}
