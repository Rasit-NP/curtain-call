package com.curtaincall.queue.infra;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

import com.curtaincall.queue.domain.Admission;
import com.curtaincall.queue.domain.QueuePosition;
import com.curtaincall.queue.domain.QueueScope;
import com.curtaincall.queue.domain.QueueStore;
import com.curtaincall.queue.domain.QueueUnavailableException;

import io.lettuce.core.RedisException;

/**
 * Redis 대기열 저장소(spec 2.6, 결정 0611·0620). 동작마다 Lua 스크립트({@code queue/queue.lua}) 하나를 EVALSHA로 보낸다.
 * 현재 시각은 scope의 값(주입한 시계)을 넘기고 Redis의 TIME은 쓰지 않는다.
 *
 * <p>Redis가 응답하지 않으면(연결 실패, 1초 시간 초과, 메모리가 차서 쓰기 거절) {@link QueueUnavailableException}이다. 다시 보내지 않는다.
 */
@Component
public class RedisQueueStore implements QueueStore {

    @SuppressWarnings("rawtypes")
    private static final RedisScript<List> SCRIPT = RedisScript.of(new ClassPathResource("queue/queue.lua"), List.class);

    private final StringRedisTemplate redis;

    public RedisQueueStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public QueuePosition enter(QueueScope scope, long userId) {
        return position(run("enter", scope, userId))
                .orElseThrow(() -> new IllegalStateException("줄 서기 뒤에 자리가 없다: 공연 " + scope.performanceId()));
    }

    @Override
    public Optional<QueuePosition> check(QueueScope scope, long userId) {
        return position(run("check", scope, userId));
    }

    @Override
    public void leave(QueueScope scope, long userId) {
        run("leave", scope, userId);
    }

    @Override
    public Admission admission(QueueScope scope, long userId) {
        Result result = run("admission", scope, userId);
        return switch (result.state()) {
            case "ADMITTED" -> Admission.ADMITTED;
            case "EXPIRED" -> Admission.EXPIRED;
            case "NONE" -> Admission.NOT_ADMITTED;
            default -> throw unexpected(result);
        };
    }

    @Override
    public void release(QueueScope scope, long userId) {
        run("release", scope, userId);
    }

    @Override
    public void clear() {
        try {
            List<String> keys = new ArrayList<>();
            try (Cursor<String> cursor = redis.scan(ScanOptions.scanOptions().match(QueueKeys.ALL_PATTERN).count(1000).build())) {
                cursor.forEachRemaining(keys::add);
            }
            if (!keys.isEmpty()) {
                redis.delete(keys);
            }
        } catch (DataAccessException | RedisException e) {
            throw new QueueUnavailableException(e);
        }
    }

    private Result run(String operation, QueueScope scope, long userId) {
        List<?> raw;
        try {
            raw = redis.execute(SCRIPT, QueueKeys.of(scope.performanceId()).asList(),
                    operation,
                    Long.toString(userId),
                    Long.toString(scope.now().toEpochMilli()),
                    Integer.toString(scope.admissionCapacity()),
                    Long.toString(QueueScope.ADMISSION_DURATION.toMillis()),
                    Long.toString(QueueScope.IDLE_LIMIT.toMillis()),
                    Long.toString(scope.timeToCleanup().toMillis()));
        } catch (DataAccessException | RedisException e) {
            throw new QueueUnavailableException(e);
        }
        if (raw == null || raw.size() != 2 || !(raw.get(0) instanceof String state) || !(raw.get(1) instanceof Long ahead)) {
            throw new IllegalStateException("대기열 스크립트의 결과가 맞지 않는다: " + raw);
        }
        return new Result(state, ahead);
    }

    private static Optional<QueuePosition> position(Result result) {
        return switch (result.state()) {
            case "ADMITTED" -> Optional.of(QueuePosition.admitted());
            case "WAITING" -> Optional.of(QueuePosition.waiting(result.ahead()));
            case "NONE" -> Optional.empty();
            default -> throw unexpected(result);
        };
    }

    private static IllegalStateException unexpected(Result result) {
        return new IllegalStateException("대기열 스크립트의 상태가 맞지 않는다: " + result.state());
    }

    /** 스크립트의 결과: 상태와 내 앞 사람 수. */
    private record Result(String state, long ahead) {
    }
}
