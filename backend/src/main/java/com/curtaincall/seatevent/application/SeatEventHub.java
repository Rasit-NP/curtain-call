package com.curtaincall.seatevent.application;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.performance.domain.SeatStatus;
import com.curtaincall.seatevent.domain.SeatChange;
import com.curtaincall.seatevent.domain.SeatEventTiming;

/**
 * 좌석 알림(R11, spec 6.16)의 공연별 상태와 판정. 서버 구조는 결정 0441이다.
 *
 * <ul>
 *   <li>알림 연결이 있는 공연만 다룬다. 공연마다 '마지막으로 알린 상태'(좌석 id → API 상태), 모은 좌석, 마지막 알림 시각, 만료 예약, 시작 시각을 둔다.
 *       첫 연결이 생길 때 그 공연의 모든 좌석을 읽어 채우고, 마지막 연결이 닫히면 지운다.</li>
 *   <li>좌석을 바꾼 트랜잭션의 알림({@link #seatsChanged})을 받으면 그 좌석을 모은다. 마지막 알림 뒤 1초가 지났으면 바로, 아니면 마지막 알림 + 1초에 보낸다.
 *       보낼 때 모은 좌석을 DB에서 다시 읽어, 연결한 지 15초가 안 된 연결에는 모든 좌석을 지금 상태로, 그 밖의 연결에는 마지막으로 알린 상태와 다른 좌석만 보낸다.
 *       보낼 좌석이 없는 연결에는 보내지 않고, 하나라도 보냈을 때만 마지막 알림 시각을 고친다.</li>
 *   <li>만료(R3): 읽은 좌석이 HELD면 그 선점의 만료 시각에 그 좌석을 다시 모은다(저장 상태는 바꾸지 않는다). 공연 시작(R7): 시작 시각에(1초 규칙을 지켜)
 *       모든 연결에 started를 보내고 닫는다. 그때 모은 좌석은 보내지 않는다.</li>
 *   <li>주석 줄: 연결하자마자 {@code : connected}, 그 뒤 15초마다 {@code : ping}. 쓰기가 실패하면 그 연결을 닫힌 것으로 보고 수에서 뺀다.</li>
 *   <li>연결 수가 한도면 새 연결을 503 CONNECTION_LIMIT_EXCEEDED로 거절한다.</li>
 * </ul>
 *
 * <p>시각은 주입한 Clock으로만 얻는다. 메서드마다 현재 시각을 한 번 읽어 그 안의 판정에 같은 값을 쓴다. 예약(모은 알림, 만료, 시작, 주석 줄)은
 * {@link #runDue()}가 지금까지 할 일을 돌리고, 다음 할 일 시각은 {@link #nextDue()}다.
 *
 * <p>스레드에 안전하지 않다. 한 스레드(SeatEventLoop)에서만 부른다. 이 상태는 백엔드 한 대의 메모리에만 있는 알림용 상태라 JVM 안에 두며,
 * 좌석의 동시성(R1·R2 등)은 여전히 DB가 보장한다(backend/CLAUDE.md).
 */
public final class SeatEventHub {

    private static final Logger log = LoggerFactory.getLogger(SeatEventHub.class);

    private final Clock clock;
    private final SeatStateReader reader;
    private final int maxConnections;
    private final Map<Long, Feed> feeds = new HashMap<>();
    private int connections;

    /** @param maxConnections 이 서버의 좌석 알림 연결 수 한도(spec 6.16, 기본 1,000) */
    public SeatEventHub(Clock clock, SeatStateReader reader, int maxConnections) {
        this.clock = clock;
        this.reader = reader;
        this.maxConnections = maxConnections;
    }

    /**
     * 공연 performanceId에 연결 하나를 더하고 {@code : connected}를 보낸다. 오류 순서(spec 6.16): 404 NOT_FOUND → 409 PERFORMANCE_STARTED →
     * 503 CONNECTION_LIMIT_EXCEEDED. 404·409는 요청 스레드가 먼저 보지만(SeatEventService), 그 뒤 여기 오기까지 공연이 시작했을 수 있어 다시 본다.
     */
    public Connection connect(long performanceId, SeatEventSink sink) {
        Instant now = clock.instant();
        Feed feed = feeds.get(performanceId);
        if (feed == null) {
            SeatStateReader.Snapshot snapshot = reader.load(performanceId, now)
                    .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "공연을 찾을 수 없습니다."));
            requireNotStarted(snapshot.startsAt(), now);
            requireCapacity();
            feed = new Feed(performanceId, snapshot.startsAt());
            feed.remember(snapshot.seats());
            feeds.put(performanceId, feed);
        } else {
            requireNotStarted(feed.startsAt, now);
            requireCapacity();
        }
        Connection connection = new Connection(performanceId, sink, now);
        feed.connections.add(connection);
        connections++;
        if (!sink.send(SeatEventFrames.CONNECTED)) {
            remove(feed, connection);
        }
        return connection;
    }

    /** 연결 하나를 뺀다(화면이 닫힘, 쓰기 실패, 시간 제한 등). 이미 빠진 연결이면 아무것도 하지 않는다. */
    public void disconnect(Connection connection) {
        Feed feed = feeds.get(connection.performanceId);
        if (feed != null) {
            remove(feed, connection);
        }
    }

    /** 좌석을 바꾼 트랜잭션들의 알림(커밋된 순서). 연결이 없는 공연과 시작한 공연의 알림은 버린다. 한 번에 받은 알림은 공연마다 한 번에 보낸다. */
    public void seatsChanged(Collection<SeatChange> changes) {
        Instant now = clock.instant();
        Map<Long, Feed> touched = new LinkedHashMap<>();
        for (SeatChange change : changes) {
            Feed feed = feeds.get(change.performanceId());
            if (feed == null || hasStarted(feed, now)) {
                continue;
            }
            feed.pending.addAll(change.seatIds());
            touched.put(feed.performanceId, feed);
        }
        touched.values().forEach(feed -> sendOrWait(feed, now));
    }

    /** LISTEN 연결을 (다시) 붙였다. 그동안의 알림을 받지 못했을 수 있으므로 알림을 받는 공연의 모든 좌석을 바뀐 것으로 보고 다시 읽어 보낸다(spec 2.4). */
    public void resyncAll() {
        Instant now = clock.instant();
        for (Feed feed : List.copyOf(feeds.values())) {
            if (!hasStarted(feed, now)) {
                feed.pending.addAll(feed.lastNotified.keySet());
                sendOrWait(feed, now);
            }
        }
    }

    /** 지금 시각까지 할 일(공연 시작, 만료, 주석 줄, 모아 둔 알림)을 돌린다. */
    public void runDue() {
        Instant now = clock.instant();
        for (Feed feed : List.copyOf(feeds.values())) {
            if (hasStarted(feed, now)) {
                if (SeatEventTiming.canSendAt(feed.lastSentAt, now)) {
                    start(feed);
                    continue;
                }
                // 시작 알림이 1초를 기다린다. 모은 좌석 변화와 만료는 보내지 않는다(started가 대신한다).
                feed.pending.clear();
                feed.flushAt = null;
                feed.expiries.clear();
                sendPings(feed, now);
                continue;
            }
            NavigableMap<Instant, Set<Long>> expired = feed.expiries.headMap(now, true);
            expired.values().forEach(feed.pending::addAll);
            expired.clear();
            sendPings(feed, now);
            if (!feed.connections.isEmpty()) {
                sendOrWait(feed, now);
            }
        }
    }

    /** 다음에 {@link #runDue()}를 돌릴 시각. 다룰 공연이 없으면 비어 있다. */
    public Optional<Instant> nextDue() {
        return feeds.values().stream().map(Feed::nextDue).min(Instant::compareTo);
    }

    /** 모든 연결을 닫고 상태를 지운다(서버가 멈출 때). */
    public void closeAll() {
        feeds.values().forEach(feed -> feed.connections.forEach(connection -> connection.sink.close()));
        feeds.clear();
        connections = 0;
    }

    /** 지금 열린 좌석 알림 연결 수(모든 공연). */
    public int connectionCount() {
        return connections;
    }

    private void requireNotStarted(Instant startsAt, Instant now) {
        if (!now.isBefore(startsAt)) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
    }

    private void requireCapacity() {
        if (connections >= maxConnections) {
            throw new ApiException(ErrorCode.CONNECTION_LIMIT_EXCEEDED);
        }
    }

    private static boolean hasStarted(Feed feed, Instant now) {
        return !now.isBefore(feed.startsAt);
    }

    private void remove(Feed feed, Connection connection) {
        if (!feed.connections.remove(connection)) {
            return;
        }
        connections--;
        if (feed.connections.isEmpty()) {
            feeds.remove(feed.performanceId, feed);
        }
    }

    /** 모은 좌석이 있으면 보낼 수 있을 때 보내고, 아니면 보낼 수 있는 시각을 정해 둔다. */
    private void sendOrWait(Feed feed, Instant now) {
        if (feed.pending.isEmpty()) {
            return;
        }
        Instant at = SeatEventTiming.earliestSendAt(feed.lastSentAt, now);
        if (feed.flushAt != null && feed.flushAt.isAfter(at)) {
            at = feed.flushAt;
        }
        if (now.isBefore(at)) {
            feed.flushAt = at;
            return;
        }
        flush(feed, now);
    }

    private void flush(Feed feed, Instant now) {
        List<SeatState> states;
        try {
            states = reader.read(feed.performanceId, List.copyOf(feed.pending), now);
        } catch (RuntimeException ex) {
            // 모은 좌석을 잃지 않고 1초 뒤 다시 읽는다. DB가 끊겼으면 LISTEN도 끊겨 다시 붙을 때 모든 좌석을 다시 읽는다.
            log.warn("좌석 알림을 보내려고 공연 {}의 좌석을 읽지 못했다. 1초 뒤 다시 읽는다.", feed.performanceId, ex);
            feed.flushAt = now.plus(SeatEventTiming.MIN_INTERVAL);
            return;
        }
        feed.pending.clear();
        feed.flushAt = null;

        List<SeatState> all = states.stream().sorted(SeatState.SEAT_ORDER).toList();
        List<SeatState> changed = all.stream().filter(seat -> feed.lastNotified.get(seat.id()) != seat.status()).toList();
        @Nullable String allFrame = all.isEmpty() ? null : SeatEventFrames.seats(all);
        @Nullable String changedFrame = changed.isEmpty() ? null : SeatEventFrames.seats(changed);
        boolean sent = false;
        for (Connection connection : List.copyOf(feed.connections)) {
            String frame = SeatEventTiming.isFresh(connection.connectedAt, now) ? allFrame : changedFrame;
            if (frame == null) {
                continue;
            }
            if (connection.sink.send(frame)) {
                sent = true;
            } else {
                remove(feed, connection);
            }
        }
        feed.remember(all);
        if (sent) {
            feed.lastSentAt = now;
        }
    }

    private void sendPings(Feed feed, Instant now) {
        for (Connection connection : List.copyOf(feed.connections)) {
            if (now.isBefore(connection.nextPingAt)) {
                continue;
            }
            if (connection.sink.send(SeatEventFrames.PING)) {
                connection.nextPingAt = now.plus(SeatEventTiming.PING_INTERVAL);
            } else {
                remove(feed, connection);
            }
        }
    }

    /** 시작 알림을 보내고 모든 연결을 닫는다. 쓰기에 실패한 연결도 닫는다. */
    private void start(Feed feed) {
        for (Connection connection : feed.connections) {
            connection.sink.send(SeatEventFrames.STARTED);
            connection.sink.close();
        }
        connections -= feed.connections.size();
        feed.connections.clear();
        feeds.remove(feed.performanceId, feed);
    }

    /** 좌석 알림 연결 하나. 서버 쪽 핸들이고, 웹 계층은 연결이 닫히면 이것으로 {@link #disconnect}를 부른다. */
    public static final class Connection {

        private final long performanceId;
        private final SeatEventSink sink;
        private final Instant connectedAt;
        private Instant nextPingAt;

        private Connection(long performanceId, SeatEventSink sink, Instant connectedAt) {
            this.performanceId = performanceId;
            this.sink = sink;
            this.connectedAt = connectedAt;
            this.nextPingAt = connectedAt.plus(SeatEventTiming.PING_INTERVAL);
        }

        public long performanceId() {
            return performanceId;
        }
    }

    /** 알림을 받는 공연 하나의 상태. */
    private static final class Feed {

        private final long performanceId;
        private final Instant startsAt;
        private final List<Connection> connections = new ArrayList<>();
        /** 마지막으로 알린 상태(첫 연결 때 읽은 상태로 채운다). 좌석 id → API 상태. */
        private final Map<Long, SeatStatus> lastNotified = new HashMap<>();
        /** 모은 좌석(바뀌었다는 알림을 받았거나 만료 시각이 된 좌석). */
        private final Set<Long> pending = new LinkedHashSet<>();
        /** 만료 시각 → 그때 다시 판정할 좌석. */
        private final NavigableMap<Instant, Set<Long>> expiries = new TreeMap<>();
        private @Nullable Instant lastSentAt;
        /** 모은 좌석을 보낼 시각(1초를 기다리거나 읽기 실패 뒤 다시 읽을 때). 모은 좌석이 없으면 null. */
        private @Nullable Instant flushAt;

        private Feed(long performanceId, Instant startsAt) {
            this.performanceId = performanceId;
            this.startsAt = startsAt;
        }

        /** 읽은 좌석 상태를 마지막으로 알린 상태로 기억하고, HELD 좌석은 그 선점의 만료 시각에 다시 판정하게 예약한다(R3). */
        private void remember(List<SeatState> seats) {
            for (SeatState seat : seats) {
                lastNotified.put(seat.id(), seat.status());
                if (seat.status() == SeatStatus.HELD && seat.expiresAt() != null) {
                    expiries.computeIfAbsent(seat.expiresAt(), at -> new HashSet<>()).add(seat.id());
                }
            }
        }

        /** 이 공연의 다음 할 일 시각: 시작 알림(1초 규칙), 모은 좌석, 만료, 주석 줄 중 가장 이른 것. */
        private Instant nextDue() {
            Instant due = SeatEventTiming.earliestSendAt(lastSentAt, startsAt);
            if (flushAt != null && flushAt.isBefore(due)) {
                due = flushAt;
            }
            if (!expiries.isEmpty() && expiries.firstKey().isBefore(due)) {
                due = expiries.firstKey();
            }
            for (Connection connection : connections) {
                if (connection.nextPingAt.isBefore(due)) {
                    due = connection.nextPingAt;
                }
            }
            return due;
        }
    }
}
