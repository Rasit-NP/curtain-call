package com.curtaincall.performance.domain;

import static org.assertj.core.api.Assertions.assertThat;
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
import org.springframework.jdbc.core.JdbcTemplate;

import com.curtaincall.support.IntegrationTest;
import com.curtaincall.support.TestPerformances;

/**
 * 작품의 DB 제약(Issue #96, spec 2.1). 응용 코드가 아니라 DB 제약으로 막히는지 SQL로 직접 넣어 확인한다.
 *
 * <ul>
 *   <li>작품 제목은 비어 있지 않고 작품마다 다르다. 공연 주기 생성과 마이그레이션이 제목으로 작품을 찾는다.</li>
 *   <li>포스터 주소는 같은 출처의 경로이거나 NULL이다(결정 0273의 제약을 작품으로 옮김). 화면이 이 값을 그대로 이미지 주소로 쓴다.</li>
 *   <li>공연은 있는 작품만 가리킨다(외래 키).</li>
 * </ul>
 */
class WorkSchemaTest extends IntegrationTest {

    private static final Instant STARTS_AT = Instant.parse("2026-12-20T10:00:00Z");

    @Autowired
    private TestPerformances performances;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private long venue;

    @BeforeEach
    void createVenue() {
        venue = performances.createVenue("작품 제약홀");
    }

    @Test
    @DisplayName("같은 제목의 작품은 포스터가 달라도 저장할 수 없다")
    void titleIsUnique() {
        performances.createWork("같은 제목", "/posters/a.svg");

        assertThatThrownBy(() -> performances.createWork("같은 제목", "/posters/b.svg")).isInstanceOf(DuplicateKeyException.class);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"", " ", "\t"})
    @DisplayName("빈 제목이나 공백뿐인 제목의 작품은 DB가 막는다")
    void blankTitleIsRejected(String title) {
        assertThatThrownBy(() -> performances.createWork(title, null)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/posters/small-room-hamlet.svg", "/a", "/posters/A_1.v2.png"})
    @DisplayName("작품 포스터 주소는 같은 출처의 경로(/ 다음에 영문·숫자로 시작하고 경로 문자만)면 저장된다")
    void sameOriginPosterPathIsAllowed(String posterUrl) {
        assertThatCode(() -> performances.createWork("포스터 작품", posterUrl)).doesNotThrowAnyException();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "https://example.com/poster.svg", "//example.com/poster.svg", "/\\example.com/poster.svg", // 다른 출처
            "posters/poster.svg", "", "/", "/posters/poster svg.svg", "/posters/poster.svg?v=1", "javascript:alert(1)",
    })
    @DisplayName("작품 포스터 주소가 같은 출처의 경로가 아니면(다른 출처, 상대 경로, 빈 값, 공백·쿼리) DB가 막는다")
    void otherPosterUrlsAreRejected(String posterUrl) {
        assertThatThrownBy(() -> performances.createWork("포스터 작품", posterUrl)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("포스터가 없는 작품(poster_url NULL)도 저장된다")
    void posterIsOptional() {
        assertThatCode(() -> performances.createWork("포스터 없는 작품", null)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("R12: 입장 인원을 정하지 않은 작품은 50이고, 1 이상만 저장된다(0과 음수는 DB가 막는다, 결정 0613)")
    void admissionCapacityDefaultsTo50AndMustBePositive() {
        long work = performances.createWork("입장 인원 기본", null);
        assertThat(jdbcTemplate.queryForObject("SELECT admission_capacity FROM works WHERE id = ?", Integer.class, work)).isEqualTo(50);

        assertThatCode(() -> performances.createWork("입장 인원 1", null, 1)).doesNotThrowAnyException();
        assertThatThrownBy(() -> performances.createWork("입장 인원 0", null, 0)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> performances.createWork("입장 인원 -1", null, -1)).isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> jdbcTemplate.update("UPDATE works SET admission_capacity = NULL WHERE id = ?", work))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("공연은 없는 작품을 가리킬 수 없다")
    void performanceMustPointToExistingWork() {
        assertThatThrownBy(() -> performances.createPerformanceOfWork(999_999L, venue, STARTS_AT, 30000))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("공연이 가리키는 작품은 지울 수 없다")
    void workInUseCannotBeDeleted() {
        long work = performances.createWork("쓰는 작품", null);
        performances.createPerformanceOfWork(work, venue, STARTS_AT, 30000);

        assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM works WHERE id = ?", work))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM works", Integer.class)).isEqualTo(1);
    }
}
