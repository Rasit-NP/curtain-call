package com.curtaincall.queue.application;

import java.time.Clock;
import java.time.Instant;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;
import com.curtaincall.queue.domain.Admission;
import com.curtaincall.queue.domain.QueuePosition;
import com.curtaincall.queue.domain.QueueScope;
import com.curtaincall.queue.domain.QueueStore;
import com.curtaincall.queue.domain.QueueUnavailableException;

/**
 * 대기열(R12·R13, spec 2.6, 6.17). 줄 서기·순서 확인·나가기와, 선점의 입장 확인·결제 승인 뒤 반납을 맡는다.
 * 판정은 저장소({@link QueueStore}, Redis의 Lua 스크립트)가 하고, 이 서비스는 공연 확인(404, R7)과 오류 코드를 맡는다.
 *
 * <p>DB 트랜잭션을 열지 않는다. 공연은 잠그지 않고 읽어 입장 인원(작품)과 시작 시각을 얻는다. 현재 시각은 동작마다 한 번 읽어 시작 판정과 대기열 판정에 함께 쓴다.
 * 저장소가 응답하지 않으면 503 QUEUE_UNAVAILABLE이다(결제 승인 뒤 반납만 기록하고 넘어간다).
 */
@Service
public class QueueService {

    private static final Logger log = LoggerFactory.getLogger(QueueService.class);

    private final Clock clock;
    private final PerformanceRepository performanceRepository;
    private final QueueStore queueStore;

    public QueueService(Clock clock, PerformanceRepository performanceRepository, QueueStore queueStore) {
        this.clock = clock;
        this.performanceRepository = performanceRepository;
        this.queueStore = queueStore;
    }

    /** 줄 서기(6.17 POST). 오류 순서(401·400은 앞에서 끝난다): 404 NOT_FOUND(공연 없음) → 409 PERFORMANCE_STARTED(R7) → 503 QUEUE_UNAVAILABLE. */
    public QueuePosition enter(long userId, long performanceId) {
        Performance performance = performance(performanceId);
        Instant now = clock.instant();
        if (performance.hasStartedAt(now)) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        QueueScope scope = scopeOf(performance, now);
        return available(() -> queueStore.enter(scope, userId));
    }

    /**
     * 내 순서 확인(6.17 GET). 오류 순서: 404 NOT_FOUND(공연 없음) → 409 PERFORMANCE_STARTED(R7, 내 자리를 줄에서 뺀다) → 503 QUEUE_UNAVAILABLE
     * → 404 NOT_FOUND(줄에 없음).
     */
    public QueuePosition check(long userId, long performanceId) {
        Performance performance = performance(performanceId);
        Instant now = clock.instant();
        QueueScope scope = scopeOf(performance, now);
        if (performance.hasStartedAt(now)) {
            // 기다리던 사람을 줄에서 뺀다(2.6). 응답은 저장소와 상관없이 409다(오류 순서상 503보다 먼저). 빼지 못한 자리는 청소로 사라진다.
            try {
                queueStore.leave(scope, userId);
            } catch (QueueUnavailableException e) {
                log.warn("시작한 공연 {}의 대기열에서 사용자 {}를 빼지 못했다(대기열 응답 없음)", scope.performanceId(), userId, e);
            }
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        return available(() -> queueStore.check(scope, userId))
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "대기열에 내 자리가 없습니다."));
    }

    /** 줄에서 나가기·입장 반납(6.17 DELETE). 줄에 없어도, 시작한 공연이어도 그대로 끝난다. 오류 순서: 404 NOT_FOUND(공연 없음) → 503 QUEUE_UNAVAILABLE. */
    public void leave(long userId, long performanceId) {
        QueueScope scope = scopeOf(performance(performanceId), clock.instant());
        available(() -> {
            queueStore.leave(scope, userId);
            return null;
        });
    }

    /**
     * 선점(6.4)의 입장 확인(R13). 공연 확인(404, R7) 뒤, DB 트랜잭션·잠금을 시작하기 전에 부른다. now는 선점이 공연 시작을 판정한 그 시각이고,
     * 이 시각으로 한 번만 판정한다. 통과하면 저장이 입장 만료 시각을 넘겨도 선점을 마친다(2.4). 오류 순서: 503 QUEUE_UNAVAILABLE
     * → 409 ADMISSION_REQUIRED(입장하지 않음) → 409 ADMISSION_EXPIRED(입장이 끝남).
     */
    public void requireAdmission(long userId, Performance performance, Instant now) {
        QueueScope scope = scopeOf(performance, now);
        Admission admission = available(() -> queueStore.admission(scope, userId));
        switch (admission) {
            case ADMITTED -> {
            }
            case NOT_ADMITTED -> throw new ApiException(ErrorCode.ADMISSION_REQUIRED);
            case EXPIRED -> throw new ApiException(ErrorCode.ADMISSION_EXPIRED);
        }
    }

    /**
     * 결제 승인(6.7)이 이번 요청에서 예매를 만들어 커밋된 뒤 그 사용자의 그 공연 입장을 반납한다(R12). 입장이 끝났거나 없으면 바꾸지 않는다.
     * 대기열이 응답하지 않거나 그 밖의 실행 오류(RuntimeException)가 나도 결제 응답은 그대로이므로 기록만 남긴다. 그 입장은 5분이 지나면 끝난다.
     * JVM 오류(Error)는 잡지 않는다(결정 0641).
     */
    public void releaseAfterPayment(long userId, Performance performance) {
        // 반납할 범위를 만드는 것도 잡는다. 결제는 이미 커밋됐으므로 실행 오류(RuntimeException)로 실패해도 결제 응답을 500으로 바꾸지 않고 기록만 한다(결정 0632).
        // JVM 오류(Error: 메모리 부족 등)는 잡지 않는다. 그런 오류는 이 요청만의 일이 아니라 서버 전체가 위험하다는 뜻이다(결정 0641).
        try {
            queueStore.release(scopeOf(performance, clock.instant()), userId);
        } catch (QueueUnavailableException e) {
            log.warn("결제 승인 뒤 공연 {}의 입장을 반납하지 못했다(사용자 {}, 대기열 응답 없음). 입장은 5분이 지나면 끝난다",
                    performance.getId(), userId, e);
        } catch (RuntimeException e) {
            log.error("결제 승인 뒤 공연 {}의 입장을 반납하지 못했다(사용자 {}, 예상하지 못한 오류). 입장은 5분이 지나면 끝난다",
                    performance.getId(), userId, e);
        }
    }

    private Performance performance(long performanceId) {
        return performanceRepository.findWithVenueAndWorkById(performanceId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "공연을 찾을 수 없습니다."));
    }

    private static QueueScope scopeOf(Performance performance, Instant now) {
        return new QueueScope(performance.getId(), performance.getWork().getAdmissionCapacity(), now, performance.getStartsAt());
    }

    private static <T> T available(Supplier<T> operation) {
        try {
            return operation.get();
        } catch (QueueUnavailableException e) {
            throw new ApiException(ErrorCode.QUEUE_UNAVAILABLE, e);
        }
    }
}
