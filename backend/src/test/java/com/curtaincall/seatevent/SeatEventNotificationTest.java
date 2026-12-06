package com.curtaincall.seatevent;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.HoldRequests.release;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.cancelSeats;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import com.curtaincall.payment.application.OrderCleanup;
import com.curtaincall.support.MutableClock;
import com.curtaincall.support.PaymentRequests;
import com.curtaincall.support.PaymentRequests.Order;
import com.curtaincall.support.SeatEventIntegrationTest;
import com.curtaincall.support.SseClient;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPerformances;

/**
 * 좌석 알림의 내용(R11, spec 2.3·2.4·6.16): 좌석을 바꾼 요청(선점·해제·결제·취소)이 커밋되면 그 좌석의 API 상태가 오고, 좌석을 바꾸지 않은 요청과 다른 공연은 오지 않는다.
 * 만료 알림(R3)과 공연 시작(R7)도 여기서 본다. 실제 PostgreSQL의 NOTIFY·LISTEN을 거친다.
 *
 * <p>같은 1초 안의 두 번째 변경은 모였다가 1초 뒤에 가므로, 차례로 일으키는 변경 사이에는 시계를 1초 옮긴다. 알림이 '오지 않음'은 뒤에 일으킨 변경(표지)의 알림이
 * 먼저 오고 그 안에 그 좌석이 없는지로 본다(결정 0443).
 */
class SeatEventNotificationTest extends SeatEventIntegrationTest {

    /** 한국 시간 2026-12-20 19:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    private static final Instant NOW = MutableClock.DEFAULT_INSTANT;
    /** R3: 선점은 5분간 유효하다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Duration HOLD_VALIDITY = Duration.ofMinutes(5);

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private OrderCleanup orderCleanup;

    private long venue;
    private long performance;
    private long a1;
    private long a2;
    private long a3;
    private long a4;
    private long a5;
    private long a10;
    private long alice;
    private long bob;
    private long carol;

    @BeforeEach
    void setUp() {
        venue = performances.createVenue("알림홀");
        performance = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT, 30000);
        a1 = performances.addSeat(performance, "A", 1, 1, 1);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
        a10 = performances.addSeat(performance, "A", 10, 2, 5);
        a3 = performances.addSeat(performance, "A", 3, 1, 3);
        a4 = performances.addSeat(performance, "A", 4, 1, 4);
        a5 = performances.addSeat(performance, "A", 5, 2, 1);
        alice = testUsers.create("alice", "alice-password", "앨리스");
        bob = testUsers.create("bob", "bob-password", "밥밥");
        carol = testUsers.create("carol", "carol-password", "캐롤");
    }

    @Test
    @DisplayName("R11: 연결한 뒤 다른 사용자가 선점하면 그 좌석이 HELD로 온다(seats 이벤트, 좌석 id와 API 상태만, 좌석 순서, 사용자·선점 없음)")
    void holdIsNotified() throws Exception {
        SseClient client = subscribe(performance);

        mockMvc.perform(hold(bob, performance, a10, a3, a2)).andExpect(status().isCreated());

        SseClient.Frame event = client.nextEvent(SseClient.WAIT);
        assertThat(event.event()).isEqualTo("seats");
        assertThat(event.data()).isEqualTo("{\"seats\":[{\"id\":" + a2 + ",\"status\":\"HELD\"},{\"id\":" + a3
                + ",\"status\":\"HELD\"},{\"id\":" + a10 + ",\"status\":\"HELD\"}]}");
    }

    @Test
    @DisplayName("R11: 해제하면 AVAILABLE, 결제가 승인되면 SOLD, 예매를 취소하면 AVAILABLE이 온다")
    void releasePaymentAndCancelAreNotified() throws Exception {
        SseClient client = subscribe(performance);
        long bobHold = holdId(mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));

        clock.advance(ONE_SECOND);
        mockMvc.perform(release(bob, bobHold)).andExpect(status().isNoContent());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "AVAILABLE"));

        clock.advance(ONE_SECOND);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a2, a3)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "HELD", a3, "HELD"));

        clock.advance(ONE_SECOND);
        long reservation = reservationId(prepareAndConfirm(alice, aliceHold).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "SOLD", a3, "SOLD"));

        clock.advance(ONE_SECOND);
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "AVAILABLE", a3, "AVAILABLE"));
    }

    @Test
    @DisplayName("R11: 되돌려진 선점(409 SEAT_ALREADY_HELD, 409 HOLD_LIMIT_EXCEEDED)은 알리지 않는다(뒤의 선점 알림에 그 좌석이 없다)")
    void rejectedHoldsAreNotNotified() throws Exception {
        SseClient client = subscribe(performance);
        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));

        clock.advance(ONE_SECOND);
        mockMvc.perform(hold(carol, performance, a2, a1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SEAT_ALREADY_HELD"));
        mockMvc.perform(hold(alice, performance, a2, a3, a4, a5, a10)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOLD_LIMIT_EXCEEDED"));
        mockMvc.perform(hold(bob, performance, a4)).andExpect(status().isCreated());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a4, "HELD"));
    }

    @Test
    @DisplayName("R11: 결제 거절(402 PAYMENT_FAILED)은 알리지 않는다")
    void declinedPaymentIsNotNotified() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));

        clock.advance(ONE_SECOND);
        toss.confirms().declineNext();
        prepareAndConfirm(alice, aliceHold).andExpect(status().isPaymentRequired());
        mockMvc.perform(hold(bob, performance, a5)).andExpect(status().isCreated());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a5, "HELD"));
    }

    @Test
    @DisplayName("R11: 결제 준비, 결과를 모르는 승인(502), 주문 정리는 좌석이 그대로라 알리지 않는다(토스로 바꿔도 알림은 그대로)")
    void prepareUnknownConfirmAndCleanupAreNotNotified() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));

        clock.advance(ONE_SECOND);
        Order order = prepareOrder(alice, aliceHold);
        toss.confirms().unknownNext(true);
        mockMvc.perform(PaymentRequests.confirm(order)).andExpect(status().isBadGateway());
        mockMvc.perform(hold(bob, performance, a5)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).as("준비·결과 모름은 알리지 않는다").isEqualTo(Map.of(a5, "HELD"));

        clock.setInstant(NOW.plus(HOLD_VALIDITY));
        seatEvents.runDue();
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "AVAILABLE"));
        clock.setInstant(NOW.plus(HOLD_VALIDITY).plus(Duration.ofMinutes(1)));
        assertThat(orderCleanup.run()).isEqualTo(1);
        mockMvc.perform(hold(carol, performance, a2)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).as("주문 정리(토스 결제 취소 포함)는 알리지 않는다").isEqualTo(Map.of(a2, "HELD"));
        assertThat(toss.cancels().callCount()).isEqualTo(1);
    }

    @Test
    @DisplayName("R11: 나눠 선물(R10)은 좌석이 그대로라 알리지 않고, 나뉜 예매를 취소하면 그 예매의 좌석만 AVAILABLE로 온다(같은 결제의 다른 예매 좌석은 SOLD 그대로, #166)")
    void splitGiftIsNotNotifiedAndSplitCancelNotifiesItsSeats() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1, a2, a3, a4)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD", a2, "HELD", a3, "HELD", a4, "HELD"));
        clock.advance(ONE_SECOND);
        long reservation = reservationId(prepareAndConfirm(alice, aliceHold).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "SOLD", a2, "SOLD", a3, "SOLD", a4, "SOLD"));

        clock.advance(ONE_SECOND);
        mockMvc.perform(giftSeats(alice, reservation, "밥밥", a3, a4)).andExpect(status().isNoContent());
        mockMvc.perform(hold(carol, performance, a5)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).as("나눠 선물은 알리지 않는다").isEqualTo(Map.of(a5, "HELD"));

        clock.advance(ONE_SECOND);
        long split = jdbcTemplate.queryForObject("SELECT id FROM reservations WHERE user_id = ?", Long.class, bob);
        mockMvc.perform(cancel(bob, split)).andExpect(status().isNoContent());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "AVAILABLE", a4, "AVAILABLE"));

        clock.advance(ONE_SECOND);
        mockMvc.perform(cancelSeats(alice, reservation, a1, a2)).andExpect(status().isNoContent());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "AVAILABLE", a2, "AVAILABLE"));
    }

    @Test
    @DisplayName("R11: 환불 거절(402 REFUND_FAILED)과 선물(R10)은 좌석이 그대로라 알리지 않는다")
    void declinedRefundAndGiftAreNotNotified() throws Exception {
        SseClient client = subscribe(performance);
        long aliceHold = holdId(mockMvc.perform(hold(alice, performance, a1, a2)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD", a2, "HELD"));
        clock.advance(ONE_SECOND);
        long reservation = reservationId(prepareAndConfirm(alice, aliceHold).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "SOLD", a2, "SOLD"));

        clock.advance(ONE_SECOND);
        toss.cancels().declineNext();
        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isPaymentRequired());
        mockMvc.perform(gift(alice, reservation, "밥밥")).andExpect(status().isNoContent());
        mockMvc.perform(hold(carol, performance, a5)).andExpect(status().isCreated());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a5, "HELD"));
    }

    @Test
    @DisplayName("R11: 다른 공연의 좌석 변화는 오지 않는다")
    void otherPerformanceIsNotNotified() throws Exception {
        long other = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT.plus(Duration.ofDays(1)), 30000);
        long otherSeat = performances.addSeat(other, "A", 1, 1, 1);
        SseClient client = subscribe(performance);
        SseClient otherClient = subscribe(other);

        mockMvc.perform(hold(bob, other, otherSeat)).andExpect(status().isCreated());
        assertThat(otherClient.nextSeats()).isEqualTo(Map.of(otherSeat, "HELD"));
        mockMvc.perform(hold(carol, performance, a5)).andExpect(status().isCreated());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a5, "HELD"));
    }

    @Test
    @DisplayName("R11: 새 연결이 공연 상세를 읽은 뒤 같은 1초 안에 원래 상태로 돌아온 좌석은, 그 연결에는 돌아온 상태로 오고 오래된 연결에는 오지 않는다")
    void freshConnectionIsCorrectedAfterRevert() throws Exception {
        SseClient old = subscribe(performance);
        advance(FIFTEEN_SECONDS);
        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());
        assertThat(old.nextSeats()).isEqualTo(Map.of(a1, "HELD"));

        SseClient fresh = subscribe(performance);
        long carolHold = holdId(mockMvc.perform(hold(carol, performance, a5)).andExpect(status().isCreated()).andReturn());
        mockMvc.perform(get("/api/performances/{id}", performance))
                .andExpect(jsonPath("$.seats[?(@.id == " + a5 + ")].status").value("HELD"));
        mockMvc.perform(release(carol, carolHold)).andExpect(status().isNoContent());
        advance(ONE_SECOND);

        assertThat(fresh.nextSeats()).as("새 연결은 화면의 A5(HELD)를 바로잡는다").isEqualTo(Map.of(a5, "AVAILABLE"));

        clock.advance(ONE_SECOND);
        mockMvc.perform(hold(alice, performance, a2)).andExpect(status().isCreated());
        assertThat(nextSeatsAdvancing(old)).as("오래된 연결에는 A5가 오지 않았다").isEqualTo(Map.of(a2, "HELD"));
    }

    @Test
    @DisplayName("R11: LISTEN 연결이 끊겼다 다시 붙으면 그동안 바뀐 좌석(받지 못한 NOTIFY)을 다시 읽어 보낸다")
    void listenReconnectResends() {
        SseClient client = subscribe(performance);
        advance(FIFTEEN_SECONDS);
        // NOTIFY 없이 좌석을 바꾼다(LISTEN이 끊긴 동안 받지 못한 변경과 같다).
        long holdId = holds.insertHold(bob, performance, "ACTIVE", clock.instant(), clock.instant().plus(HOLD_VALIDITY));
        jdbcTemplate.update("INSERT INTO hold_seats (hold_id, seat_id) VALUES (?, ?)", holdId, a3);
        holds.updateSeat(a3, "HELD", holdId);

        Integer terminated = jdbcTemplate.queryForObject("""
                SELECT count(pg_terminate_backend(pid)) FROM pg_stat_activity
                WHERE application_name = 'curtain-call-seat-events' AND datname = current_database()""", Integer.class);

        assertThat(terminated).as("끊은 LISTEN 연결").isPositive();
        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "HELD"));
    }

    @Test
    @DisplayName("R3: 좌석 알림은 만료 시각 1초 전까지 그 좌석을 알리지 않고, 만료 시각에 다시 판정해 AVAILABLE을 알린다. 저장 상태(좌석 HELD, 선점 ACTIVE)는 그대로다")
    void expiryIsNotified() throws Exception {
        SseClient client = subscribe(performance);
        long bobHold = holdId(mockMvc.perform(hold(bob, performance, a3)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "HELD"));
        Instant expiresAt = NOW.plus(HOLD_VALIDITY);

        clock.setInstant(expiresAt.minusSeconds(1));
        seatEvents.runDue();
        mockMvc.perform(hold(carol, performance, a1)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).as("1초 전에는 A3가 없다").isEqualTo(Map.of(a1, "HELD"));

        clock.setInstant(expiresAt);
        seatEvents.runDue();
        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "AVAILABLE"));
        assertThat(holds.seatStatus(a3)).isEqualTo("HELD");
        assertThat(holds.holdStatus(bobHold)).isEqualTo("ACTIVE");
    }

    @Test
    @DisplayName("R3: 알림 상태가 없는 서버(다시 시작한 뒤)에 첫 연결이 생기면, 그 전에 만든 선점의 만료 시각에 AVAILABLE을 알린다")
    void expiryOfHoldMadeBeforeFirstConnection() throws Exception {
        mockMvc.perform(hold(bob, performance, a3)).andExpect(status().isCreated());
        clock.advance(Duration.ofMinutes(2));
        SseClient client = subscribe(performance);

        clock.setInstant(NOW.plus(HOLD_VALIDITY));
        seatEvents.runDue();

        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "AVAILABLE"));
    }

    @Test
    @DisplayName("R3: 만료 시각 전에 결제·해제된 선점의 좌석은 만료 시각에 다시 알리지 않는다(결제는 SOLD, 해제는 AVAILABLE을 그때 한 번)")
    void paidOrReleasedHoldIsNotNotifiedAtExpiry() throws Exception {
        SseClient client = subscribe(performance);
        long bobHold = holdId(mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "HELD"));
        clock.advance(ONE_SECOND);
        long carolHold = holdId(mockMvc.perform(hold(carol, performance, a2)).andExpect(status().isCreated()).andReturn());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "HELD"));

        clock.advance(ONE_SECOND);
        prepareAndConfirm(bob, bobHold).andExpect(status().isCreated());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a1, "SOLD"));
        clock.advance(ONE_SECOND);
        mockMvc.perform(release(carol, carolHold)).andExpect(status().isNoContent());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a2, "AVAILABLE"));

        clock.setInstant(NOW.plus(HOLD_VALIDITY).plusSeconds(1));
        seatEvents.runDue();
        mockMvc.perform(hold(alice, performance, a5)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a5, "HELD"));
    }

    @Test
    @DisplayName("R3: 만료된 선점의 좌석을 새 선점이 덮어쓰면 저장 상태는 HELD 그대로지만 API 상태가 바뀌므로 HELD를 알린다(만료 알림 AVAILABLE 뒤)")
    void overwritingExpiredHoldIsNotified() throws Exception {
        SseClient client = subscribe(performance);
        mockMvc.perform(hold(bob, performance, a3)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "HELD"));
        clock.setInstant(NOW.plus(HOLD_VALIDITY));
        seatEvents.runDue();
        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "AVAILABLE"));

        clock.advance(ONE_SECOND);
        long carolHold = holdId(mockMvc.perform(hold(carol, performance, a3)).andExpect(status().isCreated()).andReturn());

        assertThat(client.nextSeats()).isEqualTo(Map.of(a3, "HELD"));
        assertThat(holds.seatHoldId(a3)).isEqualTo(carolHold);
    }

    @Test
    @DisplayName("R7: 연결 중에 시작 1초 전에는 started를 보내지 않고, 시작 시각이 되면 started(data {})를 보낸 뒤 연결을 닫는다. 그때 모아 둔 좌석 변화는 보내지 않는다")
    void startedIsSentAtStart() throws Exception {
        SseClient client = subscribe(performance);

        clock.setInstant(STARTS_AT.minusSeconds(1));
        seatEvents.runDue();
        mockMvc.perform(hold(bob, performance, a1)).andExpect(status().isCreated());
        assertThat(client.nextSeats()).as("1초 전에는 started가 아니다").isEqualTo(Map.of(a1, "HELD"));

        clock.setInstant(STARTS_AT.minusMillis(500));
        mockMvc.perform(hold(carol, performance, a2)).andExpect(status().isCreated());
        clock.setInstant(STARTS_AT);
        seatEvents.runDue();

        List<SseClient.Frame> rest = client.awaitEnd(SseClient.WAIT).stream().filter(frame -> !frame.isComment()).toList();
        assertThat(rest).extracting(SseClient.Frame::raw).containsExactly("event: started\ndata: {}\n\n");
        assertThat(seatEvents.connectionCount()).isZero();
    }
}
