package com.curtaincall.performance.domain;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPerformances;

/**
 * 공연의 DB 제약. 응용 코드가 아니라 DB 제약으로 막히는지 SQL로 직접 넣어 확인한다.
 *
 * <ul>
 *   <li>같은 공연장에 같은 시작 시각의 공연은 하나뿐이다(Issue #73). 공연 주기 생성은 이 제약으로 이미 있는 공연을 건너뛴다
 *       ({@code INSERT ... ON CONFLICT DO NOTHING}).</li>
 *   <li>포스터 주소는 같은 출처의 경로이거나 NULL이다(Issue #83, spec 5). 화면이 이 값을 그대로 이미지 주소로 쓰므로 다른 출처를 막는다.</li>
 * </ul>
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

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/posters/small-room-hamlet.svg", "/posters/attic-seagull.svg", "/a", "/posters/A_1.v2.png"})
    @DisplayName("포스터 주소(poster_url)는 같은 출처의 경로(/ 다음에 영문·숫자로 시작하고 경로 문자만)면 저장된다")
    void sameOriginPosterPathIsAllowed(String posterUrl) {
        assertThatCode(() -> performances.createPerformance("포스터 공연", venue, STARTS_AT.plusSeconds(60), 30000, posterUrl))
                .doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "https://example.com/poster.svg", "//example.com/poster.svg", "/\\example.com/poster.svg", // 다른 출처
            "posters/poster.svg", "", "/", "/posters/poster svg.svg", "/posters/poster.svg?v=1", "javascript:alert(1)",
    })
    @DisplayName("포스터 주소가 같은 출처의 경로가 아니면(다른 출처, 상대 경로, 빈 값, 공백·쿼리) DB가 막는다")
    void otherPosterUrlsAreRejected(String posterUrl) {
        assertThatThrownBy(() -> performances.createPerformance("포스터 공연", venue, STARTS_AT.plusSeconds(60), 30000, posterUrl))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("포스터가 없는 공연(poster_url NULL)도 저장된다")
    void posterIsOptional() {
        assertThatCode(() -> performances.createPerformance("포스터 없는 공연", venue, STARTS_AT.plusSeconds(60), 30000, null))
                .doesNotThrowAnyException();
    }
}
