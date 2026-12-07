package com.curtaincall.checkin;

import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.PaymentRequests.reservations;
import static com.curtaincall.support.ReservationRequests.cancel;
import static com.curtaincall.support.ReservationRequests.detail;
import static com.curtaincall.support.ReservationRequests.gift;
import static com.curtaincall.support.ReservationRequests.giftSeats;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.curtaincall.support.CheckInRequests;
import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestStaff;
import com.jayway.jsonpath.JsonPath;

/**
 * 예매마다 입장 코드(QR 코드에 담는 값) 하나(Issue #175, R14, spec 2.1, 6.8, 6.14, 6.15, 결정 0702). 나누거나 통째로 선물하면 새 값이 되고 바꾸기 전 값은 지난 입장 코드로 남는다.
 * 지난 입장 코드로 입장 처리하면 거절되는 것은 {@code CheckInApiTest}가 본다.
 */
class EntryCodeApiTest extends IntegrationTest {

    /** 한국 시간 2026-12-20 19:00. */
    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");
    /** 'CC1-' + 16진수 대문자 32자(결정 0702의 2번). */
    private static final String CODE_PATTERN = "CC1-[0-9A-F]{32}";

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestStaff staff;

    private long alice;
    private long bada;
    private long carol;
    private long performance;
    private final long[] seat = new long[9];

    @BeforeEach
    void createData() {
        alice = testUsers.create("alice", "alice-password", "Alice");
        bada = testUsers.create("bada", "bada-password", "바다");
        carol = testUsers.create("carol", "carol-password", "캐롤");
        long venue = performances.createVenue("코드홀");
        performance = performances.createPerformance("코드 공연", venue, STARTS_AT, 30000);
        for (int n = 1; n <= 8; n++) {
            seat[n] = performances.addSeat(performance, "A", n, 1, n);
        }
    }

    @Test
    @DisplayName("R14: 결제 승인으로 생긴 예매는 입장 코드('CC1-' + 16진수 대문자 32자)를 받아 예매 상세의 entryCode로 나오고, 예매마다 다르다")
    void paidReservationGetsEntryCode() throws Exception {
        long first = reserve(alice, seat[1], seat[2]);
        long second = reserve(bada, seat[3]);

        String firstCode = entryCodeOf(alice, first);
        String secondCode = entryCodeOf(bada, second);
        assertThat(firstCode).matches(CODE_PATTERN).isEqualTo(staff.entryCode(first));
        assertThat(secondCode).matches(CODE_PATTERN).isEqualTo(staff.entryCode(second));
        assertThat(firstCode).isNotEqualTo(secondCode);
    }

    @Test
    @DisplayName("예매 상세에 entryCode와 checkedInAt(입장 전 null)이, 내 예매에 checkedInAt(null)이 있고 내 예매에는 entryCode가 없다")
    void detailAndListFields() throws Exception {
        long reservation = reserve(alice, seat[1]);

        mockMvc.perform(detail(alice, reservation))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entryCode").isString())
                .andExpect(jsonPath("$.checkedInAt").hasJsonPath())
                .andExpect(jsonPath("$.checkedInAt").isEmpty());
        mockMvc.perform(reservations(alice))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].checkedInAt").hasJsonPath())
                .andExpect(jsonPath("$[0].checkedInAt").isEmpty())
                .andExpect(jsonPath("$[0].entryCode").doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("R14: 다른 사용자의 예매 상세는 지금처럼 404 NOT_FOUND라 입장 코드를 볼 수 없다")
    void othersCannotSeeEntryCode() throws Exception {
        long reservation = reserve(alice, seat[1]);
        mockMvc.perform(detail(bada, reservation))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NOT_FOUND"))
                .andExpect(jsonPath("$.entryCode").doesNotHaveJsonPath());
    }

    @Test
    @DisplayName("R14: 통째 선물하면 그 예매의 입장 코드가 새 값으로 바뀌고, 바꾸기 전 값이 지난 입장 코드로 남는다(그 예매 id와 선물한 시각)")
    void wholeGiftRenewsCode() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        String before = staff.entryCode(reservation);
        Instant giftedAt = STARTS_AT.minus(Duration.ofHours(2));
        clock.setInstant(giftedAt);

        mockMvc.perform(gift(alice, reservation, "바다")).andExpect(status().isNoContent());

        String after = entryCodeOf(bada, reservation);
        assertThat(after).matches(CODE_PATTERN).isNotEqualTo(before);
        assertThat(staff.retiredEntryCodes()).containsExactly(retired(before, reservation, giftedAt));
    }

    @Test
    @DisplayName("R14: 나눠 선물하면 원래 예매(남은 좌석)는 새 입장 코드를 받고 바꾸기 전 값이 지난 입장 코드로 남으며, 받는 사람의 새 예매는 또 다른 입장 코드를 받는다(세 값이 모두 다름)")
    void splitGiftRenewsBothCodes() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3]);
        String before = staff.entryCode(original);
        Instant giftedAt = STARTS_AT.minus(Duration.ofHours(3));
        clock.setInstant(giftedAt);

        mockMvc.perform(giftSeats(alice, original, "바다", seat[3])).andExpect(status().isNoContent());

        long split = onlyReservationOf(bada);
        String originalAfter = entryCodeOf(alice, original);
        String splitCode = entryCodeOf(bada, split);
        assertThat(originalAfter).matches(CODE_PATTERN);
        assertThat(splitCode).matches(CODE_PATTERN);
        assertThat(Set.of(before, originalAfter, splitCode)).hasSize(3);
        assertThat(staff.retiredEntryCodes()).containsExactly(retired(before, original, giftedAt));
    }

    @Test
    @DisplayName("R14: 남은 좌석을 다시 나눠 선물하면 원래 예매의 입장 코드가 또 바뀌고 지난 입장 코드가 둘이 된다")
    void secondSplitRenewsAgain() throws Exception {
        long original = reserve(alice, seat[1], seat[2], seat[3]);
        String first = staff.entryCode(original);
        mockMvc.perform(giftSeats(alice, original, "바다", seat[3])).andExpect(status().isNoContent());
        String second = staff.entryCode(original);
        clock.advance(Duration.ofMinutes(1));
        mockMvc.perform(giftSeats(alice, original, "캐롤", seat[2])).andExpect(status().isNoContent());

        String third = entryCodeOf(alice, original);
        assertThat(Set.of(first, second, third)).hasSize(3);
        assertThat(staff.retiredEntryCodes()).extracting(row -> row.get("entry_code")).containsExactly(first, second);
    }

    @Test
    @DisplayName("R14: 같은 선물을 다시 보내 204(아무것도 바뀌지 않음)면 입장 코드는 그대로이고 지난 입장 코드가 늘지 않는다(통째 선물, 나눠 선물)")
    void repeatedGiftKeepsCode() throws Exception {
        long whole = reserve(alice, seat[1]);
        mockMvc.perform(gift(alice, whole, "바다")).andExpect(status().isNoContent());
        long split = reserve(alice, seat[2], seat[3]);
        mockMvc.perform(giftSeats(alice, split, "캐롤", seat[3])).andExpect(status().isNoContent());
        List<String> codes = staff.entryCodes();
        List<Map<String, Object>> retiredBefore = staff.retiredEntryCodes();
        clock.advance(Duration.ofMinutes(5));

        mockMvc.perform(gift(alice, whole, "바다")).andExpect(status().isNoContent());
        mockMvc.perform(giftSeats(alice, whole, "바다", seat[1])).andExpect(status().isNoContent());
        mockMvc.perform(giftSeats(alice, split, "캐롤", seat[3])).andExpect(status().isNoContent());

        assertThat(staff.entryCodes()).isEqualTo(codes);
        assertThat(staff.retiredEntryCodes()).isEqualTo(retiredBefore);
    }

    @Test
    @DisplayName("R14: 선물이 거절되면(받는 사람 4석 초과, 없는 닉네임, 좌석 목록이 다름, 입장한 예매) 입장 코드는 그대로다")
    void rejectedGiftKeepsCode() throws Exception {
        long reservation = reserve(alice, seat[1], seat[2]);
        reserve(carol, seat[5], seat[6], seat[7]);
        String before = staff.entryCode(reservation);

        mockMvc.perform(gift(alice, reservation, "캐롤")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOLD_LIMIT_EXCEEDED"));
        mockMvc.perform(gift(alice, reservation, "없는사람")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RECIPIENT_NOT_FOUND"));
        mockMvc.perform(giftSeats(alice, reservation, "바다", seat[1], seat[8])).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_CHANGED"));
        long usher = staff.createAllVenues("usher", "안내원");
        clock.setInstant(STARTS_AT.minus(Duration.ofHours(1)));
        mockMvc.perform(CheckInRequests.byEntryCode(usher, performance, before)).andExpect(status().isOk());
        mockMvc.perform(giftSeats(alice, reservation, "바다", seat[2])).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RESERVATION_CHECKED_IN"));

        assertThat(staff.entryCode(reservation)).isEqualTo(before);
        assertThat(staff.retiredEntryCodes()).isEmpty();
    }

    @Test
    @DisplayName("R14: 예매를 취소해도 입장 코드는 그대로이고 지난 입장 코드로 옮기지 않는다")
    void cancelKeepsCode() throws Exception {
        long reservation = reserve(alice, seat[1]);
        String before = staff.entryCode(reservation);

        mockMvc.perform(cancel(alice, reservation)).andExpect(status().isNoContent());

        assertThat(staff.entryCode(reservation)).isEqualTo(before);
        assertThat(staff.retiredEntryCodes()).isEmpty();
    }

    @Test
    @DisplayName("R14: 입장 코드는 시간이 지나도 바뀌지 않는다(시계를 하루 옮겨 다시 읽어도 같음)")
    void codeDoesNotChangeOverTime() throws Exception {
        long reservation = reserve(alice, seat[1]);
        String before = entryCodeOf(alice, reservation);

        clock.advance(Duration.ofDays(1));

        assertThat(entryCodeOf(alice, reservation)).isEqualTo(before);
    }

    private static Map<String, Object> retired(String code, long reservationId, Instant at) {
        return Map.of("entry_code", code, "reservation_id", reservationId, "retired_at", Timestamp.from(at));
    }

    private long reserve(long userId, long... seatIds) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performance, seatIds)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }

    private String entryCodeOf(long owner, long reservationId) throws Exception {
        String body = mockMvc.perform(detail(owner, reservationId)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.entryCode");
    }

    private long onlyReservationOf(long userId) throws Exception {
        String body = mockMvc.perform(reservations(userId)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        List<Number> ids = JsonPath.read(body, "$[*].id");
        assertThat(ids).hasSize(1);
        return ids.get(0).longValue();
    }
}
