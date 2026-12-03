package com.curtaincall.queue.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;

import com.curtaincall.queue.domain.Admission;
import com.curtaincall.queue.domain.QueuePosition;
import com.curtaincall.queue.domain.QueueScope;
import com.curtaincall.queue.domain.QueueUnavailableException;

import io.lettuce.core.RedisCommandTimeoutException;

/**
 * Redis 대기열 저장소의 자바 쪽(결정 0620): 스크립트 결과를 자리·입장으로 바꾸기, 맞지 않는 결과, Redis 오류를 '응답 없음'으로 바꾸기.
 * 스크립트는 흉내 낸다. 판정 자체(Lua)는 통합 테스트(QueueApiTest 등)가 실제 Redis로 본다.
 */
class RedisQueueStoreTest {

    private static final QueueScope SCOPE = new QueueScope(7, 2, Instant.parse("2026-12-01T10:00:00Z"), Instant.parse("2026-12-20T10:00:00Z"));

    @Test
    @DisplayName("R12·R13: 스크립트 결과를 자리로 바꾼다: ADMITTED는 입장, WAITING은 내 앞 사람 수, NONE은 줄에 없음(순서 확인)")
    void mapsPositions() {
        assertThat(storeReturning(() -> List.of("ADMITTED", 0L)).enter(SCOPE, 1)).isEqualTo(QueuePosition.admitted());
        assertThat(storeReturning(() -> List.of("WAITING", 3L)).enter(SCOPE, 1)).isEqualTo(QueuePosition.waiting(3));
        assertThat(storeReturning(() -> List.of("WAITING", 0L)).check(SCOPE, 1)).contains(QueuePosition.waiting(0));
        assertThat(storeReturning(() -> List.of("NONE", 0L)).check(SCOPE, 1)).isEmpty();
    }

    @Test
    @DisplayName("R13: 입장 확인 결과를 바꾼다: ADMITTED는 통과, EXPIRED는 입장 끝남, NONE은 입장하지 않음")
    void mapsAdmission() {
        assertThat(storeReturning(() -> List.of("ADMITTED", 0L)).admission(SCOPE, 1)).isEqualTo(Admission.ADMITTED);
        assertThat(storeReturning(() -> List.of("EXPIRED", 0L)).admission(SCOPE, 1)).isEqualTo(Admission.EXPIRED);
        assertThat(storeReturning(() -> List.of("NONE", 0L)).admission(SCOPE, 1)).isEqualTo(Admission.NOT_ADMITTED);
    }

    @Test
    @DisplayName("R12·R13: 스크립트 결과가 맞지 않으면(없음, 개수, 종류, 모르는 상태, 줄 서기 뒤에 자리 없음) 응답 없음이 아니라 예상하지 못한 오류다")
    void rejectsMalformedResults() {
        for (Supplier<@Nullable List<?>> result : List.<Supplier<@Nullable List<?>>>of(
                () -> null, () -> List.of("WAITING"), () -> List.of("WAITING", 1L, 2L), () -> List.of(1L, 1L), () -> List.of("WAITING", "1"),
                () -> Arrays.asList("WAITING", null))) {
            assertThatThrownBy(() -> storeReturning(result).check(SCOPE, 1)).isInstanceOf(IllegalStateException.class);
        }
        assertThatThrownBy(() -> storeReturning(() -> List.of("NONE", 0L)).enter(SCOPE, 1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> storeReturning(() -> List.of("OK", 0L)).check(SCOPE, 1)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> storeReturning(() -> List.of("WAITING", 0L)).admission(SCOPE, 1)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("R13: Redis에 연결하지 못하거나 시간 안에 답이 없으면 대기열 응답 없음이다(모든 동작)")
    void redisFailuresAreUnavailable() {
        for (RuntimeException failure : List.of(new RedisConnectionFailureException("연결 실패"), new QueryTimeoutException("시간 초과"),
                new RedisCommandTimeoutException("시간 초과"))) {
            RedisQueueStore store = storeReturning(() -> {
                throw failure;
            });
            assertThatThrownBy(() -> store.enter(SCOPE, 1)).isInstanceOf(QueueUnavailableException.class).hasCause(failure);
            assertThatThrownBy(() -> store.check(SCOPE, 1)).isInstanceOf(QueueUnavailableException.class);
            assertThatThrownBy(() -> store.leave(SCOPE, 1)).isInstanceOf(QueueUnavailableException.class);
            assertThatThrownBy(() -> store.admission(SCOPE, 1)).isInstanceOf(QueueUnavailableException.class);
            assertThatThrownBy(() -> store.release(SCOPE, 1)).isInstanceOf(QueueUnavailableException.class);
        }
    }

    private static RedisQueueStore storeReturning(Supplier<@Nullable List<?>> result) {
        return new RedisQueueStore(new StringRedisTemplate() {
            @Override
            @SuppressWarnings("unchecked")
            public <T> T execute(RedisScript<T> script, List<String> keys, Object... args) {
                return (T) result.get();
            }
        });
    }
}
