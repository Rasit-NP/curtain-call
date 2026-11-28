package com.curtaincall.performance.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPerformances;

/**
 * 공연의 DB 제약(Issue #73): 같은 공연장에 같은 시작 시각의 공연은 하나뿐이다. 공연 주기 생성은 이 제약으로 이미 있는 공연을 건너뛴다
 * ({@code INSERT ... ON CONFLICT DO NOTHING}). 응용 코드가 아니라 DB 제약으로 막히는지 SQL로 직접 넣어 확인한다.
 */
class PerformanceSchemaTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");

    @Autowired
    private TestPerformances performances;

    private long venue;

    @BeforeEach
    void createVenue() {
        venue = performances.createVenue("제약홀");
        performances.createPerformance("제약 공연", venue, STARTS_AT, 30000);
    }

    @Test
    @DisplayName("같은 공연장에 시작 시각이 같은 공연은 제목·가격이 달라도 저장할 수 없다")
    void venueAndStartsAtIsUnique() {
        assertThatThrownBy(() -> performances.createPerformance("다른 제목", venue, STARTS_AT, 10000))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    @DisplayName("다른 공연장이면 같은 시각에, 같은 공연장이면 다른 시각에(1초 차이라도) 공연을 저장할 수 있다")
    void otherVenueOrOtherTimeIsAllowed() {
        long otherVenue = performances.createVenue("제약홀 2관");

        assertThatCode(() -> performances.createPerformance("같은 시각 다른 관", otherVenue, STARTS_AT, 30000)).doesNotThrowAnyException();
        assertThatCode(() -> performances.createPerformance("1초 뒤", venue, STARTS_AT.plusSeconds(1), 30000)).doesNotThrowAnyException();
    }
}
