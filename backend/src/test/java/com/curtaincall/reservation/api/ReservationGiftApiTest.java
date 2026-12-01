package com.curtaincall.reservation.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.detail;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftWithBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.AuthRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.ReservationRequests;
import com.curtaincall.support.TestHolds;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestTokens;

/**
 * 예매 선물 API(spec 6.15)와 R10. 내 예매 전체를 다른 사용자에게 닉네임으로 선물한다. 성공하면 예매의 주인이 받는 사람으로 바뀌고 보낸 사람·선물한 시각이 남으며,
 * 좌석(SOLD)·선점(PAID)·결제(SUCCEEDED, 결제한 사용자)는 그대로다(spec 2.3). 오류 검사 순서는 401 → 400 → 이미 이 받는 사람에게 선물함(204) → 404 NOT_FOUND
 * → 409 PERFORMANCE_STARTED → 409 REGIFT_NOT_ALLOWED → 404 RECIPIENT_NOT_FOUND → 400 GIFT_TO_SELF → 409 HOLD_LIMIT_EXCEEDED다.
 *
 * <p>경계는 받는 사람의 4석(보유 좌석 수 + 예매 좌석 수가 4면 허용, 5면 거절)과 취소 마감(시작 20분 전과 같은 시각에도 선물할 수 있음), 시작 1초 전이다.
 * 시작한 공연의 선물은 {@code StartedPerformanceApiTest}의 R7 행, 선물받은 예매의 취소·환불은 {@code ReservationCancelApiTest}의 R9 행,
 * 동시에 오는 요청은 {@code ReservationGiftConcurrencyTest}가 본다. 예매는 결제 API로 만든다. 결과는 응답과 DB 최종 상태로 함께 확인한다.
 */
class ReservationGiftApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. 시계의 기본 시각(2026-12-01T10:00:00Z)보다 뒤다. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R9의 취소 마감(시작 20분 전). 선물은 이 시각이 지나도 할 수 있다(R10). 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Instant CANCEL_DEADLINE = STARTS_AT.minus(Duration.ofMinutes(20));
    /** R3: 선점은 5분간 유효하다. */
    private static final Duration VALIDITY = Duration.ofMinutes(5);
    private static final int PRICE = 30000;
    private static final int SEATS = 13;

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestHolds holds;

    @Autowired
    private TestPayments payments;

    @Autowired
    private JwtEncoder jwtEncoder;

    private long alice;
    private long bob;
    private long carol;
    private long performance;
    private long otherPerformance;
    /** 좌석 A1~A13. seat[n]이 An이다(seat[0]은 쓰지 않는다). */
    private final long[] seat = new long[SEATS + 1];

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bob = testUsers.create("bob", "bob-password", "Bob");
        carol = testUsers.create("carol", "carol-password", "캐롤");
        long venue = performances.createVenue("선물홀");
        performance = performances.createPerformance("선물 공연", venue, STARTS_AT, PRICE);
        for (int n = 1; n <= SEATS; n++) {
            seat[n] = performances.addSeat(performance, "A", n, 1, n);
        }
        otherPerformance = performances.createPerformance("다른 선물 공연", venue, STARTS_AT.plus(Duration.ofDays(1)), PRICE);
    }

    @Test
    @DisplayName("R10: 시작 1시간 전에 다른 사용자의 닉네임으로 선물하면 204이고, 받는 사람의 내 예매에 giftedBy(보낸 사람 닉네임)와 함께 나오고 보낸 사람의 내 예매에서 빠지며, "
            + "좌석은 SOLD·결제는 SUCCEEDED·선점은 PAID 그대로이며, 토스를 부르지 않고 결제와 저장한 승인 응답을 바꾸지 않는다")
    void giftOneHourBeforeStart() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        long hold = holdOf(reservation);
        Map<String, Object> before = payments.reservation(reservation);
        Map<String, Object> paymentBefore = payments.paymentRowOfReservation(reservation);
        int tossCallsBefore = toss.confirms().callCount() + toss.cancels().callCount() + toss.lookups().callCount();
        Instant giftedAt = STARTS_AT.minus(Duration.ofHours(1));
        clock.setInstant(giftedAt);

        mockMvc.perform(gift(alice, reservation, "Bob"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertThat(payments.reservationGiftedBy(reservation)).isEqualTo(alice);
        assertThat(payments.reservationGiftedAt(reservation).toInstant()).isEqualTo(giftedAt);
        Map<String, Object> after = payments.reservation(reservation);
        for (String unchanged : new String[] {"performance_id", "hold_id", "amount", "reserved_at", "status", "canceled_at", "reservation_number"}) {
            assertThat(after.get(unchanged)).as(unchanged).isEqualTo(before.get(unchanged));
        }
        assertThat(payments.reservationSeatIds(reservation)).containsExactly(seat[1], seat[2]);
        // 좌석·선점·결제는 결제한 사용자(alice)의 것으로 그대로 남는다(결정 0402).
        assertThat(holds.seatStatus(seat[1])).isEqualTo("SOLD");
        assertThat(holds.seatStatus(seat[2])).isEqualTo("SOLD");
        assertThat(holds.holdStatus(hold)).isEqualTo("PAID");
        assertThat(holds.userIdOf(hold)).isEqualTo(alice);
        assertThat(payments.paymentStatusOfReservation(reservation)).isEqualTo("SUCCEEDED");
        assertThat(payments.paymentUserOfReservation(reservation)).isEqualTo(alice);
        // 선물은 토스를 부르지 않고 결제(토스 결제 키, 저장한 승인 응답 포함)를 바꾸지 않는다(spec 2.3).
        assertThat(toss.confirms().callCount() + toss.cancels().callCount() + toss.lookups().callCount()).isEqualTo(tossCallsBefore);
        assertThat(payments.paymentRowOfReservation(reservation)).isEqualTo(paymentBefore);

        mockMvc.perform(reservations(bob))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", contains(asInt(reservation))))
                .andExpect(jsonPath("$[0].giftedBy").value("Alice"))
                .andExpect(jsonPath("$[0].seats[*].id", contains(asInt(seat[1]), asInt(seat[2]))))
                .andExpect(jsonPath("$[0].amount").value(2 * PRICE));
        mockMvc.perform(reservations(alice))
                .andExpect(status().isOk())
                .andExpect(content().json("[]"));
    }

    @Test
    @DisplayName("R10: 선물한 뒤 받는 사람의 예매 상세는 200이고 giftedBy가 보낸 사람의 닉네임이며, 보낸 사람의 예매 상세는 404 NOT_FOUND다")
    void detailAfterGift() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        String number = payments.reservationNumber(reservation);

        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        mockMvc.perform(detail(bob, reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(reservation))
                .andExpect(jsonPath("$.reservationNumber").value(number))
                .andExpect(jsonPath("$.giftedBy").value("Alice"))
                .andExpect(jsonPath("$.cancellation").value("AVAILABLE"));
        expectProblem(mockMvc.perform(detail(alice, reservation)), 404, "NOT_FOUND");
    }

    @Test
    @DisplayName("R10: 받는 사람은 같은 닉네임 판정(NFC, 대소문자 무시)으로 찾는다(닉네임 'Bob'인 사용자에게 'bob'으로, '캐롤'에게 나눈 형태로 선물할 수 있다)")
    void recipientIsFoundBySameNicknameRule() throws Exception {
        long toBob = reserve(alice, performance, seat[1]);
        long toCarol = reserve(alice, performance, seat[2]);

        mockMvc.perform(gift(alice, toBob, "bob")).andExpect(status().isNoContent());
        mockMvc.perform(gift(alice, toCarol, Normalizer.normalize("캐롤", Normalizer.Form.NFD))).andExpect(status().isNoContent());

        assertThat(payments.reservationOwner(toBob)).isEqualTo(bob);
        assertThat(payments.reservationOwner(toCarol)).isEqualTo(carol);
        mockMvc.perform(reservations(bob)).andExpect(jsonPath("$[0].giftedBy").value("Alice"));
        mockMvc.perform(reservations(carol)).andExpect(jsonPath("$[0].giftedBy").value("Alice"));
    }

    @ParameterizedTest(name = "취소 마감 {0}초 뒤")
    @ValueSource(longs = {0, 1199})
    @DisplayName("R10: 취소 마감과 같은 시각(시작 20분 전)과 시작 1초 전에도 선물할 수 있다(204)")
    void giftIsAllowedAfterCancelDeadlineUntilStart(long secondsAfterDeadline) throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        Instant giftedAt = CANCEL_DEADLINE.plusSeconds(secondsAfterDeadline);
        clock.setInstant(giftedAt);

        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertThat(payments.reservationGiftedAt(reservation).toInstant()).isEqualTo(giftedAt);
    }

    @Test
    @DisplayName("R10: 받는 사람의 보유 좌석 수가 2석(예매 1석 + 유효한 선점 1석)이면 2석 예매를 선물할 수 있고, 받은 뒤에는 받는 사람이 1석도 더 선점할 수 없다")
    void recipientWithTwoSeatsCanReceiveTwo() throws Exception {
        reserve(bob, performance, seat[5]);
        createHold(bob, performance, seat[6]);
        long reservation = reserve(alice, performance, seat[1], seat[2]);

        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        expectProblem(mockMvc.perform(hold(bob, performance, seat[7])), 409, "HOLD_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("R10: 받는 사람의 보유 좌석 수가 3석(예매 2석 + 유효한 선점 1석)이면 2석 예매 선물은 409 HOLD_LIMIT_EXCEEDED이고 예매는 보낸 사람의 것 그대로다")
    void recipientWithThreeSeatsCannotReceiveTwo() throws Exception {
        reserve(bob, performance, seat[5], seat[6]);
        createHold(bob, performance, seat[7]);
        long reservation = reserve(alice, performance, seat[1], seat[2]);

        expectProblem(mockMvc.perform(gift(alice, reservation, "Bob")), 409, "HOLD_LIMIT_EXCEEDED");

        assertNotGifted(reservation, alice);
    }

    @Test
    @DisplayName("R10: 받는 사람의 만료된 선점(만료 시각과 같은 시각)과 다른 공연의 좌석은 세지 않는다(4석 예매를 선물할 수 있다)")
    void expiredHoldsAndOtherPerformancesDoNotCount() throws Exception {
        Instant heldAt = clock.instant();
        long reservation = reserve(alice, performance, seat[1], seat[2], seat[3], seat[4]);
        createHold(bob, performance, seat[5], seat[6], seat[7]);
        long[] otherSeats = new long[4];
        for (int i = 0; i < otherSeats.length; i++) {
            otherSeats[i] = performances.addSeat(otherPerformance, "B", i + 1, 1, i + 1);
        }
        reserve(bob, otherPerformance, otherSeats);
        clock.setInstant(heldAt.plus(VALIDITY));

        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
    }

    @Test
    @DisplayName("R10: 선물받은 예매를 받는 사람이 다시 선물하면(보낸 사람에게 돌려주기 포함) 409 REGIFT_NOT_ALLOWED이고 예매는 그대로다")
    void giftedReservationCannotBeGiftedAgain() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        Instant giftedAt = clock.instant();
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());
        clock.setInstant(giftedAt.plusSeconds(60));

        expectProblem(mockMvc.perform(gift(bob, reservation, "캐롤")), 409, "REGIFT_NOT_ALLOWED")
                .andExpect(jsonPath("$.detail").value("선물받은 예매는 다시 선물할 수 없습니다."));
        expectProblem(mockMvc.perform(gift(bob, reservation, "Alice")), 409, "REGIFT_NOT_ALLOWED");

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertThat(payments.reservationGiftedBy(reservation)).isEqualTo(alice);
        assertThat(payments.reservationGiftedAt(reservation).toInstant()).isEqualTo(giftedAt);
        mockMvc.perform(reservations(carol)).andExpect(content().json("[]"));
    }

    @Test
    @DisplayName("R10: 없는 닉네임이면 404 RECIPIENT_NOT_FOUND, 내 닉네임(대소문자만 다른 것 포함)이면 400 GIFT_TO_SELF이고 예매는 그대로다")
    void unknownRecipientAndSelf() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);

        expectProblem(mockMvc.perform(gift(alice, reservation, "없는회원")), 404, "RECIPIENT_NOT_FOUND")
                .andExpect(jsonPath("$.detail").value("이 닉네임의 회원을 찾을 수 없습니다."));
        expectProblem(mockMvc.perform(gift(alice, reservation, "Alice")), 400, "GIFT_TO_SELF")
                .andExpect(jsonPath("$.detail").value("본인에게는 선물할 수 없습니다."));
        expectProblem(mockMvc.perform(gift(alice, reservation, "ALICE")), 400, "GIFT_TO_SELF");

        assertNotGifted(reservation, alice);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "{}",
            "{\"recipientNickname\":null}",
            "{\"recipientNickname\":123}",
            "{\"recipientNickname\":[\"Bob\"]}",
            "{\"recipientNickname\":true}",
            "{\"recipientNickname\":\"B\"}",
            "{\"recipientNickname\":\"BobBobBobBo\"}",
            "{\"recipientNickname\":\"\"}",
            "{\"recipientNickname\":\" Bob\"}",
            "{\"recipientNickname\":\"Bob \"}",
            "{\"recipientNickname\":\"Bo b\"}",
            "{\"recipientNickname\":\"Bob!\"}",
            "{\"recipientNickname\":\"ㄱㄴ\"}",
            "{\"recipientNickname\":",
            "",
            "[\"Bob\"]",
    })
    @DisplayName("R10: recipientNickname이 없거나(null 포함) 문자열이 아니거나 닉네임 규칙에 맞지 않으면(1자, 11자, 빈 값, 공백, 특수문자, 자음만), "
            + "본문이 올바른 JSON이 아니면 400 INVALID_INPUT이고 예매는 그대로다")
    void invalidBodyIsBadRequest(String body) throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);

        expectProblem(mockMvc.perform(giftWithBody(alice, reservation, body)), 400, "INVALID_INPUT");

        assertNotGifted(reservation, alice);
    }

    @Test
    @DisplayName("R10: reservationId가 정수가 아니거나 본문이 JSON이 아니면(Content-Type) 400 INVALID_INPUT이다")
    void invalidPathAndContentTypeAreBadRequest() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        String body = ReservationRequests.giftBody("Bob");

        for (String id : new String[] {"abc", "1.5"}) {
            expectProblem(mockMvc.perform(post("/api/reservations/{reservationId}/gift", id).with(AuthRequests.asUser(alice))
                    .contentType(MediaType.APPLICATION_JSON).content(body)), 400, "INVALID_INPUT");
        }
        expectProblem(mockMvc.perform(post("/api/reservations/{reservationId}/gift", reservation).with(AuthRequests.asUser(alice))
                .contentType(MediaType.TEXT_PLAIN).content(body)), 400, "INVALID_INPUT");

        assertNotGifted(reservation, alice);
    }

    @Test
    @DisplayName("R10: 없는 예매, 다른 사용자의 예매, 취소한 예매, 다른 사람에게 이미 선물한 예매(다른 받는 사람으로 다시 보냄)는 404 NOT_FOUND이고 아무것도 바뀌지 않는다")
    void missingOthersCanceledAndGiftedAwayAreNotFound() throws Exception {
        long bobs = reserve(bob, performance, seat[1]);
        long canceled = reserve(alice, performance, seat[2]);
        mockMvc.perform(cancel(alice, canceled)).andExpect(status().isNoContent());
        long giftedAway = reserve(alice, performance, seat[3]);
        mockMvc.perform(gift(alice, giftedAway, "Bob")).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(gift(alice, giftedAway + 1000, "Bob")), 404, "NOT_FOUND")
                .andExpect(jsonPath("$.detail").value("예매를 찾을 수 없습니다."));
        expectProblem(mockMvc.perform(gift(alice, bobs, "캐롤")), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(gift(alice, canceled, "Bob")), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(gift(alice, giftedAway, "캐롤")), 404, "NOT_FOUND");

        assertNotGifted(bobs, bob);
        assertThat(payments.reservationStatus(canceled)).isEqualTo("CANCELED");
        assertThat(payments.reservationOwner(canceled)).isEqualTo(alice);
        assertThat(payments.reservationGiftedBy(canceled)).isNull();
        assertThat(payments.reservationOwner(giftedAway)).isEqualTo(bob);
        mockMvc.perform(reservations(carol)).andExpect(content().json("[]"));
    }

    @Test
    @DisplayName("R10: 같은 받는 사람에게 이미 선물한 예매를 보낸 사람이 다시 선물하면 다시 옮기지 않고 204다(그 뒤 받는 사람이 취소했거나 공연이 시작했어도)")
    void giftingAgainToTheSameRecipientIsNoContent() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        Instant giftedAt = clock.instant();
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        clock.setInstant(giftedAt.plusSeconds(60));
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());
        mockMvc.perform(gift(alice, reservation, "BOB")).andExpect(status().isNoContent());
        assertThat(payments.reservationGiftedAt(reservation).toInstant()).isEqualTo(giftedAt);

        mockMvc.perform(cancel(bob, reservation)).andExpect(status().isNoContent());
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());
        clock.setInstant(STARTS_AT.plus(Duration.ofDays(1)));
        mockMvc.perform(gift(alice, reservation, "Bob")).andExpect(status().isNoContent());

        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
        assertThat(payments.reservationGiftedBy(reservation)).isEqualTo(alice);
        assertThat(payments.reservationGiftedAt(reservation).toInstant()).isEqualTo(giftedAt);
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CANCELED");
        assertThat(toss.cancels().callCount()).as("받는 사람의 취소 한 번").isEqualTo(1);
    }

    @Test
    @DisplayName("R10: 오류 검사 순서는 400 → 이미 선물함(204) → 404 → 409 PERFORMANCE_STARTED → 409 REGIFT_NOT_ALLOWED → 404 RECIPIENT_NOT_FOUND → 400 GIFT_TO_SELF "
            + "→ 409 HOLD_LIMIT_EXCEEDED다(취소한 예매는 받는 사람이 없어도 404, 받는 사람이 4석을 넘어도 시작한 공연이면 409 PERFORMANCE_STARTED)")
    void errorOrder() throws Exception {
        long alices = reserve(alice, performance, seat[1], seat[2]);
        long bobs = reserve(bob, performance, seat[3]);
        reserve(bob, performance, seat[4], seat[5], seat[6]);
        long canceled = reserve(alice, performance, seat[7]);
        mockMvc.perform(cancel(alice, canceled)).andExpect(status().isNoContent());
        long receivedByAlice = reserve(carol, performance, seat[8]);
        mockMvc.perform(gift(carol, receivedByAlice, "Alice")).andExpect(status().isNoContent());
        long giftedToCarol = reserve(alice, performance, seat[9]);
        mockMvc.perform(gift(alice, giftedToCarol, "캐롤")).andExpect(status().isNoContent());
        mockMvc.perform(cancel(carol, giftedToCarol)).andExpect(status().isNoContent());

        // 400은 예매를 보기 전이다: 없는 예매라도 닉네임이 규칙에 맞지 않으면 400, 이미 선물한 예매라도 400.
        expectProblem(mockMvc.perform(gift(alice, alices + 1000, "B")), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(gift(alice, giftedToCarol, "캐")), 400, "INVALID_INPUT");
        // 이미 선물함(204)은 404보다 먼저다: 받는 사람이 취소한 예매라도 같은 받는 사람으로 다시 보내면 204.
        mockMvc.perform(gift(alice, giftedToCarol, "캐롤")).andExpect(status().isNoContent());
        // 404는 받는 사람 조건보다 먼저다: 취소한 예매는 받는 사람이 없어도, 다른 사용자의 예매는 나에게 보내도 404.
        expectProblem(mockMvc.perform(gift(alice, canceled, "없는회원")), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(gift(alice, bobs, "Alice")), 404, "NOT_FOUND");
        // REGIFT_NOT_ALLOWED는 받는 사람 조건보다 먼저다: 선물받은 예매는 없는 닉네임이나 나에게 보내도 409 REGIFT_NOT_ALLOWED.
        expectProblem(mockMvc.perform(gift(alice, receivedByAlice, "없는회원")), 409, "REGIFT_NOT_ALLOWED");
        expectProblem(mockMvc.perform(gift(alice, receivedByAlice, "Alice")), 409, "REGIFT_NOT_ALLOWED");
        // GIFT_TO_SELF는 4석보다 먼저다: alice는 예매 2석 + 받은 1석이라 2석을 더 가지면 5석이지만 400 GIFT_TO_SELF.
        expectProblem(mockMvc.perform(gift(alice, alices, "Alice")), 400, "GIFT_TO_SELF");
        // bob은 예매 4석이라 2석을 받으면 넘는다.
        expectProblem(mockMvc.perform(gift(alice, alices, "Bob")), 409, "HOLD_LIMIT_EXCEEDED");
        expectProblem(mockMvc.perform(gift(alice, alices, "없는회원")), 404, "RECIPIENT_NOT_FOUND");

        // 시작한 공연이면 받는 사람이 4석을 넘어도, 선물받은 예매여도 409 PERFORMANCE_STARTED다. 404는 그보다 먼저다.
        clock.setInstant(STARTS_AT);
        expectProblem(mockMvc.perform(gift(alice, alices, "Bob")), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(gift(alice, receivedByAlice, "없는회원")), 409, "PERFORMANCE_STARTED");
        expectProblem(mockMvc.perform(gift(alice, canceled, "Bob")), 404, "NOT_FOUND");

        assertNotGifted(alices, alice);
        assertNotGifted(bobs, bob);
        assertThat(payments.reservationOwner(receivedByAlice)).isEqualTo(alice);
        assertThat(payments.reservationGiftedBy(receivedByAlice)).isEqualTo(carol);
        assertThat(toss.cancels().callCount()).as("준비 단계의 취소 두 번").isEqualTo(2);
    }

    @Test
    @DisplayName("R2: 선물받은 예매의 좌석은 받는 사람의 보유 좌석 수에 들고(2석을 받은 사람은 같은 공연에 3석이면 409 HOLD_LIMIT_EXCEEDED, 2석은 201), "
            + "선물한 예매의 좌석은 보낸 사람의 수에서 빠진다(4석 예매를 선물한 사람은 다시 4석을 선점할 수 있다)")
    void giftMovesSeatsBetweenHoldLimits() throws Exception {
        long received = reserve(carol, performance, seat[1], seat[2]);
        mockMvc.perform(gift(carol, received, "Bob")).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(hold(bob, performance, seat[3], seat[4], seat[5])), 409, "HOLD_LIMIT_EXCEEDED");
        mockMvc.perform(hold(bob, performance, seat[3], seat[4])).andExpect(status().isCreated());

        long four = reserve(alice, performance, seat[6], seat[7], seat[8], seat[9]);
        expectProblem(mockMvc.perform(hold(alice, performance, seat[10])), 409, "HOLD_LIMIT_EXCEEDED");
        mockMvc.perform(gift(alice, four, "캐롤")).andExpect(status().isNoContent());
        mockMvc.perform(hold(alice, performance, seat[10], seat[11], seat[12], seat[13])).andExpect(status().isCreated());
        expectProblem(mockMvc.perform(hold(carol, performance, seat[10])), 409, "HOLD_LIMIT_EXCEEDED");
    }

    @Test
    @DisplayName("R6: 유효한 토큰이면 예매를 선물할 수 있다(같은 요청에 토큰이 없으면 401 AUTH_REQUIRED이고 예매가 옮겨지지 않는다)")
    void validTokenCanGift() throws Exception {
        long reservation = reserve(alice, performance, seat[1], seat[2]);
        String token = TestTokens.sign(jwtEncoder, alice, clock.instant(), clock.instant().plus(Duration.ofHours(1)));
        String body = ReservationRequests.giftBody("Bob");

        expectProblem(mockMvc.perform(post("/api/reservations/{reservationId}/gift", reservation)
                .contentType(MediaType.APPLICATION_JSON).content(body)), 401, "AUTH_REQUIRED");
        assertNotGifted(reservation, alice);

        mockMvc.perform(post("/api/reservations/{reservationId}/gift", reservation)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
        assertThat(payments.reservationOwner(reservation)).isEqualTo(bob);
    }

    /** 예매가 선물되지 않았다: 주인이 owner이고 보낸 사람·선물한 시각이 없으며, owner의 내 예매에 giftedBy 없이 남고 좌석은 SOLD다. */
    private void assertNotGifted(long reservation, long owner) throws Exception {
        assertThat(payments.reservationOwner(reservation)).isEqualTo(owner);
        assertThat(payments.reservationGiftedBy(reservation)).isNull();
        assertThat(payments.reservationGiftedAt(reservation)).isNull();
        assertThat(payments.reservationStatus(reservation)).isEqualTo("CONFIRMED");
        for (long seatId : payments.reservationSeatIds(reservation)) {
            assertThat(holds.seatStatus(seatId)).as("좌석 " + seatId).isEqualTo("SOLD");
        }
        mockMvc.perform(reservations(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == " + reservation + ")]").isNotEmpty())
                .andExpect(jsonPath("$[?(@.id == " + reservation + ")].giftedBy", contains((Object) null)));
    }

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long performanceId, long... seatIds) throws Exception {
        long holdId = createHold(userId, performanceId, seatIds);
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    private long createHold(long userId, long performanceId, long... seatIds) throws Exception {
        return holdId(mockMvc.perform(hold(userId, performanceId, seatIds)).andExpect(status().isCreated()).andReturn());
    }

    private long holdOf(long reservation) {
        return ((Number) payments.reservation(reservation).get("hold_id")).longValue();
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    /** JsonPath는 작은 정수를 Integer로 읽는다. 테스트 데이터의 id는 작으므로 int로 바꿔 비교한다. */
    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
