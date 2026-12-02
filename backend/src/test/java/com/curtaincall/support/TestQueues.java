package com.curtaincall.support;

import java.util.Set;

import org.springframework.data.redis.core.StringRedisTemplate;

import com.curtaincall.queue.domain.QueueScope;
import com.curtaincall.queue.infra.QueueKeys;

/**
 * 통합 테스트가 대기열(Redis) 상태를 직접 보고 만든다. 대기열 테스트는 줄 서기를 API로 하고({@link QueueRequests}), 결과를 응답과 함께 이 값으로 확인한다.
 *
 * <p>{@link #admit}은 대기열을 거치지 않고 사용자를 바로 입장시킨다(입장 만료 = 지금 + 5분). 선점이 목적이 아닌 테스트(R1~R11)가
 * 선점 전에 입장해야 해서(R13) 쓰며, 입장 인원을 보지 않는다. 대기열 규칙(R12·R13) 테스트는 이것 대신 줄 서기 API로 입장시킨다.
 */
public class TestQueues {

    private final StringRedisTemplate redis;
    private final MutableClock clock;

    public TestQueues(StringRedisTemplate redis, MutableClock clock) {
        this.redis = redis;
        this.clock = clock;
    }

    /** 사용자를 공연에 지금 시각으로 입장시킨다(대기열을 거치지 않음). 끝난 입장 기록과 기다리는 자리는 지운다. */
    public void admit(long performanceId, long userId) {
        QueueKeys keys = QueueKeys.of(performanceId);
        String user = Long.toString(userId);
        redis.opsForZSet().remove(keys.waiting(), user);
        redis.opsForZSet().remove(keys.seen(), user);
        redis.opsForZSet().remove(keys.ended(), user);
        redis.opsForZSet().add(keys.admitted(), user, clock.instant().plus(QueueScope.ADMISSION_DURATION).toEpochMilli());
    }

    /** 공연에 입장해 있는 사용자 id(저장된 대로, 만료 판정 전). */
    public Set<String> admitted(long performanceId) {
        return redis.opsForZSet().range(QueueKeys.of(performanceId).admitted(), 0, -1);
    }

    /** 공연에서 기다리는 사용자 id(순번 순서, 무응답 판정 전). */
    public Set<String> waiting(long performanceId) {
        return redis.opsForZSet().range(QueueKeys.of(performanceId).waiting(), 0, -1);
    }

    /** 키의 남은 수명(ms). 없으면 -2, 수명이 없으면 -1. */
    public long ttlMillis(String key) {
        Long ttl = redis.execute(connection -> connection.keyCommands().pTtl(key.getBytes(java.nio.charset.StandardCharsets.UTF_8)), true);
        return ttl == null ? -2 : ttl;
    }

    /** 모든 대기열 키의 수. */
    public int countKeys() {
        Set<String> keys = redis.keys(QueueKeys.ALL_PATTERN);
        return keys == null ? 0 : keys.size();
    }

    /** 모든 공연의 대기열 키를 지운다. */
    public void clear() {
        Set<String> keys = redis.keys(QueueKeys.ALL_PATTERN);
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }
}
