package com.curtaincall.seatevent.domain;

import java.time.Duration;
import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 좌석 알림(R11, spec 6.16)의 시각 규칙. 판정은 주입한 Clock으로 얻은 현재 시각으로 한다.
 *
 * <ul>
 *   <li>보내는 때: 한 연결에 알림(seats, started)은 1초에 한 번을 넘지 않는다. 마지막 알림을 보낸 지 1초가 지났으면(1초와 같으면 지난 것) 바로 보낸다.</li>
 *   <li>새 연결: 연결한 지 15초가 지나지 않은 연결(14.999초까지)에는 바뀌었다가 돌아온 좌석도 지금 상태로 보낸다. 15초가 되면 보내지 않는다.</li>
 *   <li>주석 줄: 연결하자마자 {@code : connected}, 그 뒤 15초마다 {@code : ping}. 주석 줄은 알림이 아니다(1초 규칙에 세지 않는다).</li>
 * </ul>
 */
public final class SeatEventTiming {

    /** 한 연결에 알림은 이 간격보다 자주 가지 않는다(R11). */
    public static final Duration MIN_INTERVAL = Duration.ofSeconds(1);

    /** 연결한 뒤 이 시간이 지나기 전까지는 새 연결이다(spec 2.4, 6.16, 결정 0441). */
    public static final Duration FRESH_CONNECTION = Duration.ofSeconds(15);

    /** 주석 줄 {@code : ping}의 간격(spec 6.16, 결정 0441). */
    public static final Duration PING_INTERVAL = Duration.ofSeconds(15);

    private SeatEventTiming() {
    }

    /** 마지막 알림 시각 lastSentAt(보낸 적이 없으면 null) 뒤 now에 알림을 보낼 수 있는지. */
    public static boolean canSendAt(@Nullable Instant lastSentAt, Instant now) {
        return lastSentAt == null || !now.isBefore(lastSentAt.plus(MIN_INTERVAL));
    }

    /** 알림을 보낼 수 있는 가장 이른 시각: 보낸 적이 없으면 now, 아니면 lastSentAt + 1초와 now 중 늦은 쪽. */
    public static Instant earliestSendAt(@Nullable Instant lastSentAt, Instant now) {
        return canSendAt(lastSentAt, now) ? now : lastSentAt.plus(MIN_INTERVAL);
    }

    /** connectedAt에 연결한 연결이 now에 새 연결인지(연결한 지 15초가 지나지 않음). */
    public static boolean isFresh(Instant connectedAt, Instant now) {
        return now.isBefore(connectedAt.plus(FRESH_CONNECTION));
    }
}
