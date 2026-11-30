package com.curtaincall.seatevent.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.StringJoiner;

import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.performance.domain.SeatStatus;
import com.curtaincall.seatevent.domain.SeatChange;
import com.curtaincall.support.MutableClock;

/**
 * 좌석 알림의 공연별 상태와 판정(R11, R3의 만료 알림, R7의 started, spec 6.16, 결정 0441). 스프링·DB 없이 흉내 DB와 흉내 연결로 본다.
 *
 * <p>시각은 {@link MutableClock}으로 옮기고, 예약(모아 보낸 알림, 만료, 시작, 주석 줄)은 {@link SeatEventHub#runDue()}로 돌린다.
 * 명세의 경계(마지막 알림 뒤 1초, 연결 뒤 15초, 만료 시각, 시작 시각)를 그대로 쓴다.
 */
class SeatEventHubTest {

    /** 한국 시간 18:00:00. */
    private static final Instant T0 = Instant.parse("2026-12-20T09:00:00Z");
    /** 한국 시간 19:00 공연. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Duration FIVE_MINUTES = Duration.ofMinutes(5);

    private MutableClock clock;
    private FakeSeats db;
    private SeatEventHub hub;
    private long performance;
    private long a2;
    private long a3;
    private long a5;
    private long a10;
    private long b1;

    @BeforeEach
    void setUp() {
        clock = new MutableClock();
        clock.setInstant(T0);
        db = new FakeSeats();
        hub = new SeatEventHub(clock, db, 3);
        performance = db.performance(STARTS_AT);
        a2 = db.seat(performance, "A", 2);
        a3 = db.seat(performance, "A", 3);
        a5 = db.seat(performance, "A", 5);
        a10 = db.seat(performance, "A", 10);
        b1 = db.seat(performance, "B", 1);
    }

    @Nested
    @DisplayName("연결")
    class Connecting {

        @Test
        @DisplayName("연결하면 바로 ': connected'만 보내고, 그 공연의 좌석을 처음 한 번만 읽는다")
        void connectSendsConnectedComment() {
            FakeSink first = new FakeSink();
            FakeSink second = new FakeSink();

            hub.connect(performance, first);
            hub.connect(performance, second);

            assertThat(first.frames).containsExactly(": connected\n\n");
            assertThat(second.frames).containsExactly(": connected\n\n");
            assertThat(db.loads).isEqualTo(1);
            assertThat(hub.connectionCount()).isEqualTo(2);
        }

        @Test
        @DisplayName("R7: 요청 검사(409) 뒤 등록하는 사이에 시작 시각이 지났으면 연결하고, 곧바로 started를 보낸 뒤 닫는다(연결 중에 시작한 것과 같다)")
        void startedWhileConnecting() {
            clock.setInstant(STARTS_AT);
            FakeSink sink = new FakeSink();

            hub.connect(performance, sink);
            assertThat(hub.nextDue()).contains(STARTS_AT);
            hub.runDue();

            assertThat(sink.frames).containsExactly(": connected\n\n", "event: started\ndata: {}\n\n");
            assertThat(sink.closed).isTrue();
            assertThat(hub.connectionCount()).isZero();
        }

        @Test
        @DisplayName("R7: 시작 1ms 전에는 연결된다")
        void connectJustBeforeStart() {
            clock.setInstant(STARTS_AT.minusMillis(1));

            hub.connect(performance, new FakeSink());

            assertThat(hub.connectionCount()).isEqualTo(1);
        }

        @Test
        @DisplayName("없는 공연이면 404 NOT_FOUND다")
        void missingPerformance() {
            assertThatThrownBy(() -> hub.connect(999, new FakeSink()))
                    .isInstanceOfSatisfying(ApiException.class, ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.NOT_FOUND));
            assertThat(hub.connectionCount()).isZero();
        }

        @Test
        @DisplayName("연결 수가 한도(여기서는 3)에 닿으면 새 연결은 503 CONNECTION_LIMIT_EXCEEDED이고(다른 공연 포함) 이미 있는 연결은 그대로이며, 하나가 닫히면 다시 연결된다")
        void connectionLimit() {
            long other = db.performance(STARTS_AT);
            SeatEventHub.Connection first = hub.connect(performance, new FakeSink());
            hub.connect(performance, new FakeSink());
            FakeSink third = new FakeSink();
            hub.connect(other, third);

            assertThatThrownBy(() -> hub.connect(performance, new FakeSink()))
                    .isInstanceOfSatisfying(ApiException.class,
                            ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.CONNECTION_LIMIT_EXCEEDED));
            assertThat(hub.connectionCount()).isEqualTo(3);
            assertThat(third.closed).isFalse();

            hub.disconnect(first);
            hub.connect(other, new FakeSink());

            assertThat(hub.connectionCount()).isEqualTo(3);
        }

        @Test
        @DisplayName("연결 수가 한도면 처음 연결하는 공연도 503 CONNECTION_LIMIT_EXCEEDED이고 그 공연의 좌석을 읽지 않는다")
        void connectionLimitForNewPerformance() {
            for (int i = 0; i < 3; i++) {
                hub.connect(performance, new FakeSink());
            }
            long other = db.performance(STARTS_AT);

            assertThatThrownBy(() -> hub.connect(other, new FakeSink()))
                    .isInstanceOfSatisfying(ApiException.class,
                            ex -> assertThat(ex.errorCode()).isEqualTo(ErrorCode.CONNECTION_LIMIT_EXCEEDED));
            assertThat(db.loads).isEqualTo(1);
        }

        @Test
        @DisplayName("연결하자마자 ': connected' 쓰기가 실패하면(그 사이 화면이 닫힘) 연결로 세지 않고, 그 공연의 다른 연결이 없으면 상태도 지운다")
        void connectedWriteFailure() {
            FakeSink gone = new FakeSink();
            gone.failing = true;

            hub.connect(performance, gone);

            assertThat(hub.connectionCount()).isZero();
            assertThat(hub.nextDue()).isEmpty();
        }

        @Test
        @DisplayName("마지막 연결이 닫히면 그 공연의 상태를 지운다: 그 뒤의 변경은 읽지 않고, 다시 연결하면 처음부터 읽는다. 같은 연결을 두 번 닫아도 된다")
        void lastDisconnectForgetsPerformance() {
            SeatEventHub.Connection connection = hub.connect(performance, new FakeSink());

            hub.disconnect(connection);
            hub.disconnect(connection);
            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            assertThat(db.reads).isZero();
            assertThat(hub.connectionCount()).isZero();
            assertThat(hub.nextDue()).isEmpty();

            hub.connect(performance, new FakeSink());
            assertThat(db.loads).isEqualTo(2);
        }
    }

    @Nested
    @DisplayName("R11: 바뀐 좌석 보내기")
    class Sending {

        @Test
        @DisplayName("R11: 마지막 알림을 보낸 지 1초가 지났으면(보낸 적 없음 포함) 바뀐 좌석을 바로 보낸다(혼자 바뀜, 좌석 id와 API 상태만)")
        void loneChangeIsSentImmediately() {
            FakeSink sink = oldConnection();

            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"));
        }

        @Test
        @DisplayName("R11: 마지막 알림 뒤 0.999초의 변경은 모았다가 1초가 될 때 한 번에 보내고, 그 뒤 1초가 지난 변경은 바로 보낸다")
        void changesWithinOneSecondAreBatched() {
            FakeSink sink = oldConnection();
            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            clock.setInstant(T0.plusMillis(999));
            db.hold(a5, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"));
            assertThat(hub.nextDue()).contains(T0.plusSeconds(1));

            clock.setInstant(T0.plusSeconds(1));
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), seats(a5, "HELD"));

            clock.setInstant(T0.plusSeconds(2));
            db.sell(a5);
            notifyChanged(performance, a5);

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), seats(a5, "HELD"), seats(a5, "SOLD"));
        }

        @Test
        @DisplayName("R11: 모으는 동안 바뀌었다가 마지막으로 알린 상태로 돌아온 좌석은 보내지 않고, 보낼 좌석이 없으면 알림이 없으며 마지막 알림 시각도 그대로다(A5를 선점했다가 해제)")
        void revertedSeatIsNotSent() {
            FakeSink sink = oldConnection();
            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            clock.setInstant(T0.plusMillis(300));
            db.hold(a5, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);
            clock.setInstant(T0.plusMillis(600));
            db.release(a5);
            notifyChanged(performance, a5);
            clock.setInstant(T0.plusSeconds(1));
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"));

            // 1초에 보낸 것이 없으므로 다음 변경은 마지막으로 보낸 0초 + 1초 뒤라 바로 간다.
            clock.setInstant(T0.plusMillis(1200));
            db.hold(b1, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, b1);

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), seats(b1, "HELD"));
        }

        @Test
        @DisplayName("R11: 연결한 지 14.999초인 연결에는 돌아온 좌석도 지금 상태로 보내고, 15초가 된 연결에는 보내지 않는다")
        void freshConnectionGetsRevertedSeats() {
            FakeSink fifteen = new FakeSink();
            FakeSink almostFifteen = new FakeSink();
            hub.connect(performance, fifteen);
            clock.setInstant(T0.plusMillis(1));
            hub.connect(performance, almostFifteen);

            clock.setInstant(T0.plusSeconds(14));
            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);
            clock.setInstant(T0.plusMillis(14_300));
            db.hold(a5, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);
            clock.setInstant(T0.plusMillis(14_600));
            db.release(a5);
            notifyChanged(performance, a5);
            clock.setInstant(T0.plusSeconds(15));
            hub.runDue();

            assertThat(fifteen.events()).containsExactly(seats(a3, "HELD"));
            assertThat(almostFifteen.events()).containsExactly(seats(a3, "HELD"), seats(a5, "AVAILABLE"));
        }

        @Test
        @DisplayName("R11: 새 연결에는 바뀌지 않은 좌석도 묶음의 모든 좌석을 지금 상태로 보내고, 오래된 연결에는 바뀐 좌석만 보낸다")
        void freshAndOldConnectionsInOneBatch() {
            FakeSink old = oldConnection();
            FakeSink fresh = new FakeSink();
            hub.connect(performance, fresh);

            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3, a5);

            assertThat(old.events()).containsExactly(seats(a3, "HELD"));
            assertThat(fresh.events()).containsExactly(seats(a3, "HELD", a5, "AVAILABLE"));
        }

        @Test
        @DisplayName("R11: 한 번에 받은 여러 알림은 한 이벤트로 보내고, 좌석은 좌석 순서(A2, A10, B1)다")
        void oneEventInSeatOrder() {
            FakeSink sink = oldConnection();

            db.hold(b1, T0.plus(FIVE_MINUTES));
            db.hold(a10, T0.plus(FIVE_MINUTES));
            db.hold(a2, T0.plus(FIVE_MINUTES));
            hub.seatsChanged(List.of(new SeatChange(performance, List.of(b1, a10)), new SeatChange(performance, List.of(a2))));

            assertThat(sink.events()).containsExactly(seats(a2, "HELD", a10, "HELD", b1, "HELD"));
        }

        @Test
        @DisplayName("R11: 다른 공연의 좌석 변화는 오지 않고, 연결이 없는 공연의 알림은 DB를 읽지 않고 버린다")
        void otherPerformance() {
            long other = db.performance(STARTS_AT);
            long otherSeat = db.seat(other, "A", 1);
            long quiet = db.performance(STARTS_AT);
            long quietSeat = db.seat(quiet, "A", 1);
            FakeSink mine = oldConnection();
            FakeSink theirs = new FakeSink();
            clock.setInstant(T0.minusSeconds(20));
            hub.connect(other, theirs);
            clock.setInstant(T0);

            db.hold(otherSeat, T0.plus(FIVE_MINUTES));
            db.hold(quietSeat, T0.plus(FIVE_MINUTES));
            hub.seatsChanged(List.of(new SeatChange(other, List.of(otherSeat)), new SeatChange(quiet, List.of(quietSeat))));

            assertThat(mine.events()).isEmpty();
            assertThat(theirs.events()).containsExactly(seats(otherSeat, "HELD"));
            assertThat(db.readPerformances).containsExactly(other);
        }

        @Test
        @DisplayName("R11: LISTEN 연결을 다시 붙인 뒤(resyncAll) 알림을 받는 공연의 모든 좌석을 다시 읽어 바뀐 좌석을 보낸다")
        void resyncAfterListenReconnect() {
            FakeSink sink = oldConnection();
            db.hold(a5, T0.plus(FIVE_MINUTES)); // 이 변경의 NOTIFY를 받지 못했다.

            hub.resyncAll();

            assertThat(sink.events()).containsExactly(seats(a5, "HELD"));
        }

        @Test
        @DisplayName("R11: 보낼 때 DB를 읽지 못하면 모은 좌석을 잃지 않고 1초 뒤 다시 읽어 보낸다")
        void readFailureIsRetried() {
            FakeSink sink = oldConnection();
            db.hold(a3, T0.plus(FIVE_MINUTES));
            db.failNextRead = true;

            notifyChanged(performance, a3);

            assertThat(sink.events()).isEmpty();
            assertThat(hub.nextDue()).contains(T0.plusSeconds(1));

            clock.setInstant(T0.plusSeconds(1));
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"));
        }

        @Test
        @DisplayName("R11: 읽기에 실패한 뒤 1초 안에 받은 변경은 바로 읽지 않고 다시 읽을 때 함께 보낸다(앞서 보낸 알림이 있어도 다시 읽는 시각까지 기다린다)")
        void changesDuringRetryWait() {
            FakeSink sink = oldConnection();
            db.hold(a2, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a2);
            clock.setInstant(T0.plusSeconds(2));
            db.hold(a3, T0.plus(FIVE_MINUTES));
            db.failNextRead = true;
            notifyChanged(performance, a3);
            assertThat(hub.nextDue()).contains(T0.plusSeconds(3));

            clock.setInstant(T0.plusMillis(2500));
            db.hold(a5, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);
            assertThat(db.reads).as("다시 읽는 시각 전에는 읽지 않는다").isEqualTo(2);

            clock.setInstant(T0.plusSeconds(3));
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a2, "HELD"), seats(a3, "HELD", a5, "HELD"));
        }

        @Test
        @DisplayName("R11: 알림의 좌석이 그 공연에 없으면(읽은 좌석이 없으면) 새 연결에도 아무것도 보내지 않는다")
        void unknownSeatsAreNotSent() {
            FakeSink fresh = new FakeSink();
            hub.connect(performance, fresh);

            notifyChanged(performance, 999L);

            assertThat(fresh.events()).isEmpty();
            assertThat(db.reads).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("R3: 만료 알림")
    class Expiry {

        @Test
        @DisplayName("R3: 처음 읽을 때 HELD였던 좌석은 만료 시각 1ms 전에 알리지 않고, 만료 시각에 다시 판정해 AVAILABLE을 알린다(서버가 다시 시작한 뒤의 첫 연결)")
        void heldAtLoadExpires() {
            Instant expiresAt = T0.plus(FIVE_MINUTES);
            db.hold(a3, expiresAt);
            FakeSink sink = oldConnection();

            clock.setInstant(expiresAt.minusMillis(1));
            hub.runDue();
            assertThat(sink.events()).isEmpty();

            clock.setInstant(expiresAt);
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a3, "AVAILABLE"));
            assertThat(db.storedStatus(a3)).as("저장 상태는 바꾸지 않는다").isEqualTo(SeatStatus.HELD);
        }

        @Test
        @DisplayName("R3: 연결한 뒤 선점된 좌석도 그 선점의 만료 시각에 AVAILABLE을 알린다")
        void heldAfterConnectExpires() {
            FakeSink sink = oldConnection();
            Instant expiresAt = T0.plus(FIVE_MINUTES);
            db.hold(a3, expiresAt);
            notifyChanged(performance, a3);

            assertThat(hub.nextDue()).hasValueSatisfying(due -> assertThat(due).isBeforeOrEqualTo(expiresAt));
            clock.setInstant(expiresAt);
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), seats(a3, "AVAILABLE"));
        }

        @Test
        @DisplayName("R3: 만료 시각 전에 결제·해제된 선점의 좌석은 만료 시각에 다시 알리지 않는다(결제는 SOLD, 해제는 AVAILABLE을 그때 한 번)")
        void paidOrReleasedBeforeExpiry() {
            Instant expiresAt = T0.plus(FIVE_MINUTES);
            db.hold(a3, expiresAt);
            db.hold(a5, expiresAt);
            FakeSink sink = oldConnection();

            clock.setInstant(T0.plusSeconds(10));
            db.sell(a3);
            db.release(a5);
            notifyChanged(performance, a3, a5);
            clock.setInstant(expiresAt);
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "SOLD", a5, "AVAILABLE"));
        }

        @Test
        @DisplayName("R3: 만료된 선점의 좌석을 새 선점이 덮어쓰면 저장 상태는 HELD 그대로지만 AVAILABLE 알림 뒤에 HELD를 알린다")
        void overwrittenExpiredHold() {
            Instant expiresAt = T0.plus(FIVE_MINUTES);
            db.hold(a3, expiresAt);
            FakeSink sink = oldConnection();
            clock.setInstant(expiresAt);
            hub.runDue();

            clock.setInstant(expiresAt.plusSeconds(3));
            db.hold(a3, expiresAt.plusSeconds(3).plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            assertThat(sink.events()).containsExactly(seats(a3, "AVAILABLE"), seats(a3, "HELD"));
        }

        @Test
        @DisplayName("R3: 만료도 1초 규칙을 지킨다(마지막 알림 뒤 0.5초에 만료되면 1초가 될 때 보낸다)")
        void expiryRespectsOneSecond() {
            Instant expiresAt = T0.plus(FIVE_MINUTES);
            db.hold(a3, expiresAt);
            FakeSink sink = oldConnection();
            clock.setInstant(expiresAt.minusMillis(500));
            db.hold(a5, expiresAt.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);

            clock.setInstant(expiresAt);
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a5, "HELD"));

            clock.setInstant(expiresAt.plusMillis(500));
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a5, "HELD"), seats(a3, "AVAILABLE"));
        }
    }

    @Nested
    @DisplayName("R7: 공연 시작")
    class Start {

        @Test
        @DisplayName("R7: 시작 1ms 전에는 started를 보내지 않고, 시작 시각에 started를 보낸 뒤 연결을 닫으며 공연의 상태를 지운다")
        void startedAtStartsAt() {
            FakeSink sink = oldConnection();

            clock.setInstant(STARTS_AT.minusMillis(1));
            hub.runDue();
            assertThat(sink.events()).isEmpty();
            assertThat(sink.closed).isFalse();

            clock.setInstant(STARTS_AT);
            hub.runDue();
            assertThat(sink.events()).containsExactly("event: started\ndata: {}\n\n");
            assertThat(sink.closed).isTrue();
            assertThat(hub.connectionCount()).isZero();
            assertThat(hub.nextDue()).isEmpty();
        }

        @Test
        @DisplayName("R7: 마지막 좌석 알림을 보낸 지 1초가 지나지 않아 시작 시각이 되면 started는 1초가 지날 때 가고, 그때 모아 둔 좌석 변화는 보내지 않는다")
        void startedWaitsOneSecond() {
            FakeSink sink = oldConnection();
            clock.setInstant(STARTS_AT.minusMillis(500));
            db.hold(a3, STARTS_AT.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);
            clock.setInstant(STARTS_AT.minusMillis(200));
            db.hold(a5, STARTS_AT.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);

            clock.setInstant(STARTS_AT);
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a3, "HELD"));
            assertThat(hub.nextDue()).contains(STARTS_AT.plusMillis(500));

            clock.setInstant(STARTS_AT.plusMillis(500));
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), "event: started\ndata: {}\n\n");
            assertThat(sink.closed).isTrue();
        }

        @Test
        @DisplayName("R7: 시작 시각이 지났는데 아직 started를 보내기 전이면(보낸 알림이 없어도) 그 뒤 받은 좌석 변화와 다시 맞추기는 보내지 않고 started만 간다")
        void changesBeforeStartedIsSentAreIgnored() {
            FakeSink sink = oldConnection();
            clock.setInstant(STARTS_AT.plusMillis(100));
            db.hold(a3, STARTS_AT.plus(FIVE_MINUTES));

            notifyChanged(performance, a3);
            hub.resyncAll();
            hub.runDue();

            assertThat(sink.events()).containsExactly("event: started\ndata: {}\n\n");
            assertThat(db.reads).isZero();
        }

        @Test
        @DisplayName("R7: started가 1초를 기다리는 동안에는 그 사이의 만료도 돌리지 않는다(다음 할 일은 started)")
        void expiryWhileWaitingForStarted() {
            db.hold(a5, STARTS_AT.plusMillis(200));
            FakeSink sink = oldConnection();
            clock.setInstant(STARTS_AT.minusMillis(500));
            db.hold(a3, STARTS_AT.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            clock.setInstant(STARTS_AT);
            hub.runDue();

            assertThat(hub.nextDue()).contains(STARTS_AT.plusMillis(500));
            clock.setInstant(STARTS_AT.plusMillis(500));
            hub.runDue();
            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), "event: started\ndata: {}\n\n");
        }

        @Test
        @DisplayName("R7: 시작 시각이 지난 뒤 받은 좌석 변화는 보내지 않는다(started가 대신한다)")
        void changesAfterStartAreIgnored() {
            FakeSink sink = oldConnection();
            clock.setInstant(STARTS_AT.minusMillis(500));
            db.hold(a3, STARTS_AT.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            clock.setInstant(STARTS_AT.plusMillis(100));
            db.hold(a5, STARTS_AT.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);
            clock.setInstant(STARTS_AT.plusMillis(500));
            hub.runDue();

            assertThat(sink.events()).containsExactly(seats(a3, "HELD"), "event: started\ndata: {}\n\n");
        }
    }

    @Nested
    @DisplayName("주석 줄과 쓰기 실패")
    class PingsAndFailures {

        @Test
        @DisplayName("연결한 뒤 14.999초에는 ': ping'을 보내지 않고 15초에 보내며, 그 뒤 15초마다 보낸다. 주석 줄은 알림의 1초 규칙에 세지 않는다")
        void pingEveryFifteenSeconds() {
            FakeSink sink = new FakeSink();
            hub.connect(performance, sink);

            clock.setInstant(T0.plusMillis(14_999));
            hub.runDue();
            assertThat(sink.frames).containsExactly(": connected\n\n");

            clock.setInstant(T0.plusSeconds(15));
            hub.runDue();
            assertThat(sink.frames).containsExactly(": connected\n\n", ": ping\n\n");

            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);
            assertThat(sink.events()).as("ping 바로 뒤의 변경도 바로 간다").containsExactly(seats(a3, "HELD"));

            clock.setInstant(T0.plusSeconds(30));
            hub.runDue();
            assertThat(sink.frames).endsWith(": ping\n\n");
            assertThat(sink.frames.stream().filter(": ping\n\n"::equals)).hasSize(2);
        }

        @Test
        @DisplayName("주석 줄 쓰기가 실패하면(화면이 닫힘) 그 연결을 닫고 수에서 뺀다")
        void pingFailureRemovesConnection() {
            FakeSink gone = new FakeSink();
            FakeSink alive = new FakeSink();
            hub.connect(performance, gone);
            hub.connect(performance, alive);
            gone.failing = true;

            clock.setInstant(T0.plusSeconds(15));
            hub.runDue();

            assertThat(hub.connectionCount()).isEqualTo(1);
            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);
            assertThat(alive.events()).isNotEmpty();
            assertThat(gone.frames).containsExactly(": connected\n\n");
        }

        @Test
        @DisplayName("주석 줄 쓰기가 실패해 공연의 연결이 모두 빠지면, 같은 때 만료 시각이 된 좌석도 DB를 읽지 않는다")
        void noReadAfterLastConnectionDies() {
            db.hold(a3, T0.plusSeconds(15));
            FakeSink gone = new FakeSink();
            hub.connect(performance, gone);
            gone.failing = true;

            clock.setInstant(T0.plusSeconds(15));
            hub.runDue();

            assertThat(hub.connectionCount()).isZero();
            assertThat(db.reads).isZero();
        }

        @Test
        @DisplayName("알림 쓰기가 실패한 연결은 수에서 빼고, 다른 연결에 보냈으면 마지막 알림 시각을 고친다")
        void eventFailureRemovesConnection() {
            FakeSink gone = oldConnection();
            FakeSink alive = oldConnection();
            gone.failing = true;

            db.hold(a3, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a3);

            assertThat(hub.connectionCount()).isEqualTo(1);
            assertThat(alive.events()).containsExactly(seats(a3, "HELD"));

            clock.setInstant(T0.plusMillis(500));
            db.hold(a5, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a5);
            assertThat(alive.events()).as("0.5초 뒤의 변경은 모은다").containsExactly(seats(a3, "HELD"));
        }

        @Test
        @DisplayName("모든 연결을 닫으면(서버가 멈출 때) 연결마다 닫고 상태를 모두 지운다")
        void closeAll() {
            FakeSink first = new FakeSink();
            FakeSink second = new FakeSink();
            hub.connect(performance, first);
            hub.connect(db.performance(STARTS_AT), second);

            hub.closeAll();

            assertThat(first.closed).isTrue();
            assertThat(second.closed).isTrue();
            assertThat(hub.connectionCount()).isZero();
            assertThat(hub.nextDue()).isEmpty();
        }

        @Test
        @DisplayName("다음 할 일 시각은 주석 줄, 모은 알림, 만료, 시작 중 가장 이른 시각이다")
        void nextDue() {
            assertThat(hub.nextDue()).isEmpty();
            db.hold(a3, T0.plusSeconds(10));
            db.hold(a5, T0.plusMillis(10_500));
            hub.connect(performance, new FakeSink());
            assertThat(hub.nextDue()).as("가장 이른 만료").contains(T0.plusSeconds(10));

            clock.setInstant(T0.plusSeconds(10));
            hub.runDue();
            assertThat(hub.nextDue()).as("다음 만료").contains(T0.plusMillis(10_500));

            clock.setInstant(T0.plusMillis(10_200));
            db.hold(a2, T0.plus(FIVE_MINUTES));
            notifyChanged(performance, a2);
            assertThat(hub.nextDue()).as("모은 좌석(11초)보다 만료(10.5초)가 먼저").contains(T0.plusMillis(10_500));

            clock.setInstant(T0.plusMillis(10_500));
            hub.runDue();
            assertThat(hub.nextDue()).as("모은 좌석(11초)이 주석 줄(15초)보다 먼저").contains(T0.plusSeconds(11));

            clock.setInstant(T0.plusSeconds(11));
            hub.runDue();
            assertThat(hub.nextDue()).as("주석 줄이 시작보다 먼저").contains(T0.plusSeconds(15));
        }
    }

    /** 지금으로부터 20초 전에 연결한(새 연결이 아닌) 연결. 그동안 밀린 주석 줄은 지금 보내 둔다(다음 주석 줄은 지금 + 15초). */
    private FakeSink oldConnection() {
        Instant now = clock.instant();
        FakeSink sink = new FakeSink();
        clock.setInstant(now.minusSeconds(20));
        hub.connect(performance, sink);
        clock.setInstant(now);
        hub.runDue();
        return sink;
    }

    private void notifyChanged(long performanceId, Long... seatIds) {
        hub.seatsChanged(List.of(new SeatChange(performanceId, List.of(seatIds))));
    }

    /** seats 이벤트 덩어리. 인자는 (좌석 id, 상태)를 차례로 늘어놓는다. */
    private static String seats(Object... idAndStatus) {
        StringJoiner items = new StringJoiner(",");
        for (int i = 0; i < idAndStatus.length; i += 2) {
            items.add("{\"id\":" + idAndStatus[i] + ",\"status\":\"" + idAndStatus[i + 1] + "\"}");
        }
        return "event: seats\ndata: {\"seats\":[" + items + "]}\n\n";
    }

    /** 흉내 연결. 쓴 덩어리를 기억하고, 쓰기 실패를 흉내 낼 수 있다. */
    private static final class FakeSink implements SeatEventSink {

        final List<String> frames = new ArrayList<>();
        boolean failing;
        boolean closed;

        @Override
        public boolean send(String frame) {
            if (failing) {
                return false;
            }
            frames.add(frame);
            return true;
        }

        @Override
        public void close() {
            closed = true;
        }

        /** 주석 줄을 뺀 이벤트. */
        List<String> events() {
            return frames.stream().filter(frame -> !frame.startsWith(":")).toList();
        }
    }

    /** 흉내 DB: 좌석의 저장 상태와 그 좌석을 잡은 선점의 만료 시각을 두고, 읽는 시각으로 API 상태를 판정한다(spec 2.2). */
    private static final class FakeSeats implements SeatStateReader {

        private record Stored(long id, String row, int number, SeatStatus status, @Nullable Instant holdExpiresAt) {
        }

        private final Map<Long, Instant> startsAt = new HashMap<>();
        private final Map<Long, Map<Long, Stored>> seats = new HashMap<>();
        private long nextId = 1;
        int loads;
        int reads;
        final List<Long> readPerformances = new ArrayList<>();
        boolean failNextRead;

        long performance(Instant start) {
            long id = nextId++;
            startsAt.put(id, start);
            seats.put(id, new LinkedHashMap<>());
            return id;
        }

        long seat(long performanceId, String row, int number) {
            long id = nextId++;
            seats.get(performanceId).put(id, new Stored(id, row, number, SeatStatus.AVAILABLE, null));
            return id;
        }

        void hold(long seatId, Instant expiresAt) {
            update(seatId, SeatStatus.HELD, expiresAt);
        }

        void release(long seatId) {
            update(seatId, SeatStatus.AVAILABLE, null);
        }

        void sell(long seatId) {
            update(seatId, SeatStatus.SOLD, null);
        }

        SeatStatus storedStatus(long seatId) {
            return find(seatId).status();
        }

        private void update(long seatId, SeatStatus status, @Nullable Instant expiresAt) {
            Stored stored = find(seatId);
            seats.values().forEach(byId -> byId.computeIfPresent(seatId,
                    (id, old) -> new Stored(id, stored.row(), stored.number(), status, expiresAt)));
        }

        private Stored find(long seatId) {
            return seats.values().stream().map(byId -> byId.get(seatId)).filter(s -> s != null).findFirst().orElseThrow();
        }

        @Override
        public Optional<Snapshot> load(long performanceId, Instant now) {
            if (!startsAt.containsKey(performanceId)) {
                return Optional.empty();
            }
            loads++;
            return Optional.of(new Snapshot(startsAt.get(performanceId),
                    seats.get(performanceId).values().stream().map(seat -> state(seat, now)).toList()));
        }

        @Override
        public List<SeatState> read(long performanceId, Collection<Long> seatIds, Instant now) {
            reads++;
            readPerformances.add(performanceId);
            if (failNextRead) {
                failNextRead = false;
                throw new IllegalStateException("DB를 읽지 못했다(테스트가 지정)");
            }
            return seats.get(performanceId).values().stream()
                    .filter(seat -> seatIds.contains(seat.id()))
                    .map(seat -> state(seat, now))
                    .toList();
        }

        private static SeatState state(Stored seat, Instant now) {
            if (seat.status() == SeatStatus.HELD && seat.holdExpiresAt() != null && now.isBefore(seat.holdExpiresAt())) {
                return new SeatState(seat.id(), seat.row(), seat.number(), SeatStatus.HELD, seat.holdExpiresAt());
            }
            SeatStatus status = seat.status() == SeatStatus.HELD ? SeatStatus.AVAILABLE : seat.status();
            return new SeatState(seat.id(), seat.row(), seat.number(), status, null);
        }
    }
}
