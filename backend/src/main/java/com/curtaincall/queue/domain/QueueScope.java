package com.curtaincall.queue.domain;

import java.time.Duration;
import java.time.Instant;

/**
 * 대기열 동작 하나가 판정에 쓰는 값(spec 2.6): 공연, 그 공연 작품의 입장 인원, 주입한 시계로 읽은 현재 시각, 공연 시작 시각.
 *
 * <p>입장 5분과 무응답 2분은 명세 값이다. 키는 공연 시작 + 1시간에 지운다(청소만, 판정은 저장한 시각과 현재 시각으로 한다).
 * 지우는 때는 현재 시각에서 남은 시간으로 건다. Redis 시계의 절대 시각으로 걸면 테스트처럼 주입한 시계가 실제 시각과 다를 때 키가 바로 지워진다(결정 0620).
 */
public record QueueScope(long performanceId, int admissionCapacity, Instant now, Instant startsAt) {

    /** 입장은 서버가 입장시킨 순간부터 5분간 유효하다(R13). */
    public static final Duration ADMISSION_DURATION = Duration.ofMinutes(5);
    /** 기다리는 사람이 이만큼 줄 서기·순서 확인을 하지 않으면 줄에서 뺀다(R12). */
    public static final Duration IDLE_LIMIT = Duration.ofMinutes(2);
    /** 공연 시작 뒤 이만큼 지나면 그 공연의 키를 지운다(청소). */
    public static final Duration CLEANUP_AFTER_START = Duration.ofHours(1);

    /** 키를 지울 때까지 남은 시간(1ms 이상). 시작한 지 1시간이 지난 공연(나가기만 온다)은 곧바로 지워진다. */
    public Duration timeToCleanup() {
        Duration left = Duration.between(now, startsAt.plus(CLEANUP_AFTER_START));
        return left.compareTo(Duration.ofMillis(1)) < 0 ? Duration.ofMillis(1) : left;
    }
}
