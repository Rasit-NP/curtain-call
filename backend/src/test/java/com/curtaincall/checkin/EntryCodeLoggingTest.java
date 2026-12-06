package com.curtaincall.checkin;

import static com.curtaincall.support.CheckInRequests.byEntryCode;
import static com.curtaincall.support.CheckInRequests.withBody;
import static com.curtaincall.support.HoldRequests.hold;
import static com.curtaincall.support.HoldRequests.holdId;
import static com.curtaincall.support.PaymentRequests.reservationId;
import static com.curtaincall.support.ReservationRequests.detail;
import static com.curtaincall.support.ReservationRequests.gift;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.logging.LogLevel;
import org.springframework.boot.logging.LoggingSystem;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPerformances;
import com.curtaincall.support.TestStaff;

/**
 * 입장 코드는 들고 있으면 입장할 수 있는 값이라 로그·예외 메시지에 남기지 않는다(Issue #175, spec 2.7). 이 앱의 로그를 DEBUG까지 켜고 입장 처리(성공, 모르는 표, 예전 QR 코드,
 * 이미 입장, 다른 회차, 잘못된 본문)와 입장 코드를 바꾸는 선물·예매 상세를 부른 뒤 출력에 그 값이 없는지 본다.
 */
@ExtendWith(OutputCaptureExtension.class)
class EntryCodeLoggingTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-01T12:00:00Z");
    private static final String APP_LOGGER = "com.curtaincall";
    /** 지어낸 입장 코드 모양의 표지. 형식이 맞고 어디에도 없다. */
    private static final String MADE_UP = "CC1-FACEFEEDFACEFEEDFACEFEEDFACEFEED";

    @Autowired
    private TestPerformances performances;

    @Autowired
    private TestStaff staff;

    @Autowired
    private LoggingSystem loggingSystem;

    private long alice;
    private long usher;
    private long performance;
    private long other;
    private long seat1;
    private long seat2;
    private long otherSeat;

    @BeforeEach
    void setUp() {
        loggingSystem.setLogLevel(APP_LOGGER, LogLevel.DEBUG);
        alice = testUsers.create("alice", "alice-password", "Alice");
        testUsers.create("bada", "bada-password", "바다");
        usher = staff.createAllVenues("usher", "안내원");
        long venue = performances.createVenue("로그홀");
        performance = performances.createPerformance("로그 공연", venue, STARTS_AT, 30000);
        seat1 = performances.addSeat(performance, "A", 1, 1, 1);
        seat2 = performances.addSeat(performance, "A", 2, 1, 2);
        other = performances.createPerformance("로그 공연", venue, STARTS_AT.plusSeconds(86400), 30000);
        otherSeat = performances.addSeat(other, "A", 1, 1, 1);
    }

    @AfterEach
    void restoreLogLevel() {
        loggingSystem.setLogLevel(APP_LOGGER, null);
    }

    @Test
    @DisplayName("입장 처리·선물·예매 상세의 응답과 거절이 입장 코드(지금 값, 지난 값, 지어낸 값)를 로그에 남기지 않는다(앱 로그 DEBUG)")
    void entryCodesAreNotLogged(CapturedOutput output) throws Exception {
        long gifted = reserve(alice, performance, seat1);
        String retired = staff.entryCode(gifted);
        mockMvc.perform(gift(alice, gifted, "바다")).andExpect(status().isNoContent());
        String renewed = staff.entryCode(gifted);
        long mine = reserve(alice, performance, seat2);
        String current = staff.entryCode(mine);
        long otherTicket = reserve(alice, other, otherSeat);
        String otherCode = staff.entryCode(otherTicket);

        mockMvc.perform(detail(alice, mine)).andExpect(status().isOk());
        mockMvc.perform(byEntryCode(usher, performance, current)).andExpect(status().isOk());
        mockMvc.perform(byEntryCode(usher, performance, current)).andExpect(status().isConflict());
        mockMvc.perform(byEntryCode(usher, performance, retired)).andExpect(status().isConflict());
        mockMvc.perform(byEntryCode(usher, performance, otherCode)).andExpect(status().isConflict());
        mockMvc.perform(byEntryCode(usher, performance, MADE_UP)).andExpect(status().isNotFound());
        mockMvc.perform(byEntryCode(usher, performance, MADE_UP + "X".repeat(70))).andExpect(status().isBadRequest());
        mockMvc.perform(withBody(usher, performance, "{\"entryCode\":\"" + renewed + "\",\"reservationNumber\":\"2026-1201-0000-0000\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(withBody(usher, performance, "{\"entryCode\":\"" + renewed + "\"")).andExpect(status().isBadRequest());
        mockMvc.perform(withBody(alice, performance, "{\"entryCode\":\"" + renewed + "\"}")).andExpect(status().isForbidden());

        assertThat(output.getAll()).as("요청 오류의 DEBUG 로그가 실제로 켜져 있다").contains("요청 오류");
        for (String code : new String[] {retired, renewed, current, otherCode, MADE_UP}) {
            assertThat(output.getAll()).doesNotContain(code);
        }
    }

    private long reserve(long userId, long performanceId, long seatId) throws Exception {
        long holdId = holdId(mockMvc.perform(hold(userId, performanceId, seatId)).andExpect(status().isCreated()).andReturn());
        return reservationId(prepareAndConfirm(userId, holdId).andExpect(status().isCreated()).andReturn());
    }
}
