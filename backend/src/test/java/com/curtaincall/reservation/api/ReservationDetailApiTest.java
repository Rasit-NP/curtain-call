package com.curtaincall.reservation.api;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.detail;
import static com.curtaincall.support.ReservationRequests.gift;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasKey;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import com.curtaincall.support.AuthRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPayments;
import com.curtaincall.support.TestPerformances;

/**
 * 내 예매 상세 API(spec 6.14)와 응답 객체 ReservationDetail·SeatPlace(spec 5). 예매번호(spec 2.1)와 cancellation(R9, spec 2.2)을 담는다.
 * 시작한 공연의 상세(CLOSED)는 {@code StartedPerformanceApiTest}의 R7 행이 본다. 예매는 결제 API로 만든다.
 */
class ReservationDetailApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** R9: 시작 20분 전부터는 앱으로 취소할 수 없다. 구현의 상수를 쓰지 않고 명세 값을 그대로 쓴다. */
    private static final Instant DEADLINE = STARTS_AT.minus(Duration.ofMinutes(20));
    private static final String NUMBER_FORMAT = "\\d{4}-\\d{4}-\\d{4}-\\d{4}";

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestPayments payments;

    private long alice;
    private long bob;
    private long performance;
    private long b1;
    private long a10;
    private long a2;

    @BeforeEach
    void createUsersAndSeats() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bob = testUsers.create("bob", "bob-password", "Bob");
        long venue = performances.createVenue("상세홀");
        performance = performances.createPerformance("작은 방의 햄릿", venue, STARTS_AT, 30000, "/posters/small-room-hamlet.svg");
        // id 순서, 요청 순서와 다른 표시 순서(A2, A10, B1)와 통로(A10은 격자 4번째 칸)를 만든다.
        b1 = performances.addSeat(performance, "B", 1, 2, 1);
        a10 = performances.addSeat(performance, "A", 10, 1, 4);
        a2 = performances.addSeat(performance, "A", 2, 1, 2);
    }

    @Test
    @DisplayName("예매 상세의 모양은 ReservationDetail이다: 예매번호, PerformanceSummary(posterUrl 포함), row·number 오름차순의 SeatRef, amount, reservedAt, "
            + "cancellation, 그 공연의 모든 좌석 위치(seatMap, 상태 없음, 좌석 순서), giftedBy(선물받은 예매가 아니면 null이고 항목은 늘 있다, #110), splittable(#166), entryCode·checkedInAt(#173)")
    void detailShape() throws Exception {
        clock.setInstant(Instant.parse("2026-12-01T10:03:00Z"));
        long reservation = reserve(alice, b1, a2);
        // 다른 사용자가 산 좌석도 seatMap에 들어간다(상태는 담지 않는다).
        reserve(bob, a10);
        clock.setInstant(DEADLINE.minusSeconds(1));

        mockMvc.perform(detail(alice, reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.*", hasSize(12)))
                .andExpect(jsonPath("$.splittable").value(true))
                .andExpect(jsonPath("$.entryCode", matchesPattern("CC1-[0-9A-F]{32}")))
                .andExpect(jsonPath("$", hasKey("checkedInAt")))
                .andExpect(jsonPath("$.checkedInAt").value(nullValue()))
                .andExpect(jsonPath("$", hasKey("giftedBy")))
                .andExpect(jsonPath("$.giftedBy").value(nullValue()))
                .andExpect(jsonPath("$.id").value(reservation))
                .andExpect(jsonPath("$.reservationNumber").value(payments.reservationNumber(reservation)))
                .andExpect(jsonPath("$.reservationNumber", matchesPattern("2026-1201-\\d{4}-\\d{4}")))
                .andExpect(jsonPath("$.performance.*", hasSize(6)))
                .andExpect(jsonPath("$.performance.id").value(performance))
                .andExpect(jsonPath("$.performance.title").value("작은 방의 햄릿"))
                .andExpect(jsonPath("$.performance.venue").value("상세홀"))
                .andExpect(jsonPath("$.performance.startsAt").value("2026-12-20T10:00:00Z"))
                .andExpect(jsonPath("$.performance.price").value(30000))
                .andExpect(jsonPath("$.performance.posterUrl").value("/posters/small-room-hamlet.svg"))
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(a2), asInt(b1))))
                .andExpect(jsonPath("$.seats[*].row", contains("A", "B")))
                .andExpect(jsonPath("$.seats[*].number", contains(2, 1)))
                .andExpect(jsonPath("$.seats[0].*", hasSize(3)))
                .andExpect(jsonPath("$.amount").value(60000))
                .andExpect(jsonPath("$.reservedAt").value("2026-12-01T10:03:00Z"))
                .andExpect(jsonPath("$.cancellation").value("AVAILABLE"))
                .andExpect(jsonPath("$.seatMap[*].id", contains(asInt(a2), asInt(a10), asInt(b1))))
                .andExpect(jsonPath("$.seatMap[*].row", contains("A", "A", "B")))
                .andExpect(jsonPath("$.seatMap[*].number", contains(2, 10, 1)))
                .andExpect(jsonPath("$.seatMap[*].gridRow", contains(1, 1, 2)))
                .andExpect(jsonPath("$.seatMap[*].gridColumn", contains(2, 4, 1)))
                .andExpect(jsonPath("$.seatMap[*].*", hasSize(15)));
    }

    @Test
    @DisplayName("없는 예매·다른 사용자의 예매·취소한 예매의 상세는 404 NOT_FOUND이고, reservationId가 정수가 아니면 400 INVALID_INPUT이다")
    void missingOthersAndCanceledAreNotFound() throws Exception {
        long bobs = reserve(bob, a10);
        long canceled = reserve(alice, a2);
        mockMvc.perform(cancel(alice, canceled)).andExpect(status().isNoContent());

        expectProblem(mockMvc.perform(detail(alice, bobs + 1000)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(detail(alice, bobs)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(detail(alice, canceled)), 404, "NOT_FOUND");
        expectProblem(mockMvc.perform(get("/api/reservations/{reservationId}", "abc").with(AuthRequests.asUser(alice))), 400, "INVALID_INPUT");
        expectProblem(mockMvc.perform(get("/api/reservations/{reservationId}", "1.5").with(AuthRequests.asUser(alice))), 400, "INVALID_INPUT");
        mockMvc.perform(detail(bob, bobs)).andExpect(status().isOk());
    }

    @Test
    @DisplayName("R9: 예매 상세의 cancellation은 응답을 만들 때의 서버 시각으로 판정한다(시작 20분 1초 전 AVAILABLE, 20분 전과 시작 1초 전 ON_SITE, 시작 시각 CLOSED)")
    void cancellationFollowsServerTime() throws Exception {
        long reservation = reserve(alice, a2);

        clock.setInstant(DEADLINE.minusSeconds(1));
        mockMvc.perform(detail(alice, reservation)).andExpect(jsonPath("$.cancellation").value("AVAILABLE"));
        clock.setInstant(DEADLINE);
        mockMvc.perform(detail(alice, reservation)).andExpect(jsonPath("$.cancellation").value("ON_SITE"));
        clock.setInstant(STARTS_AT.minusSeconds(1));
        mockMvc.perform(detail(alice, reservation)).andExpect(jsonPath("$.cancellation").value("ON_SITE"));
        clock.setInstant(STARTS_AT);
        mockMvc.perform(detail(alice, reservation)).andExpect(jsonPath("$.cancellation").value("CLOSED"));
    }

    @Test
    @DisplayName("결제로 만든 예매의 예매번호는 예매한 한국 날짜로 시작하고(15:00Z 1초 전과 그 시각) 예매마다 다르다")
    void reservationNumberUsesKoreanDateOfPayment() throws Exception {
        clock.setInstant(Instant.parse("2026-12-01T14:59:59Z"));
        long before = reserve(alice, a2);
        clock.setInstant(Instant.parse("2026-12-01T15:00:00Z"));
        long at = reserve(alice, b1);
        long other = reserve(bob, a10);

        assertThat(payments.reservationNumber(before)).matches("2026-1201-\\d{4}-\\d{4}");
        assertThat(payments.reservationNumber(at)).matches("2026-1202-\\d{4}-\\d{4}");
        assertThat(payments.reservationNumber(other)).matches("2026-1202-\\d{4}-\\d{4}");
        assertThat(payments.reservationNumbers()).doesNotHaveDuplicates().allMatch(number -> number.matches(NUMBER_FORMAT));
        mockMvc.perform(detail(alice, at)).andExpect(jsonPath("$.reservationNumber").value(payments.reservationNumber(at)));
        // 결제 응답(Reservation)과 내 예매(MyReservation = Reservation + giftedBy·splittable·checkedInAt)에는 예매번호를 넣지 않는다(이미 저장된 멱등 응답과 모양이 같아야 한다, spec 5).
        mockMvc.perform(reservations(alice))
                .andExpect(jsonPath("$[0].*", hasSize(8)))
                .andExpect(jsonPath("$[0].reservationNumber").doesNotExist());
    }

    @Test
    @DisplayName("예매 상세의 giftedBy는 선물받은 예매면 보낸 사람의 닉네임(저장한 대로), 아니면 null이다. 예매번호·reservedAt·amount는 결제할 때의 값 그대로다(#110)")
    void giftedByIsSenderNickname() throws Exception {
        clock.setInstant(Instant.parse("2026-12-01T10:03:00Z"));
        long gifted = reserve(alice, b1, a2);
        long own = reserve(bob, a10);
        String number = payments.reservationNumber(gifted);
        clock.setInstant(Instant.parse("2026-12-02T10:00:00Z"));
        mockMvc.perform(gift(alice, gifted, "bob")).andExpect(status().isNoContent());

        mockMvc.perform(detail(bob, gifted))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.giftedBy").value("Alice"))
                .andExpect(jsonPath("$.reservationNumber").value(number))
                .andExpect(jsonPath("$.reservedAt").value("2026-12-01T10:03:00Z"))
                .andExpect(jsonPath("$.amount").value(60000))
                .andExpect(jsonPath("$.seats[*].id", contains(asInt(a2), asInt(b1))));
        mockMvc.perform(detail(bob, own))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.giftedBy").value(nullValue()));
    }

    /** 선점하고 결제해 예매를 만들고 예매 id를 돌려준다. */
    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    private static ResultActions expectProblem(ResultActions result, int status, String code) throws Exception {
        return result.andExpect(status().is(status))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.code").value(code));
    }

    /** JsonPath는 작은 정수를 Integer로 읽는다. 테스트 데이터의 id는 작으므로 int로 바꿔 비교한다. */
    private static int asInt(long id) {
        return Math.toIntExact(id);
    }
}
