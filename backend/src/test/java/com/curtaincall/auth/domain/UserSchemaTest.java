package com.curtaincall.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;

import com.curtaincall.support.IntegrationTest;

/**
 * 사용자 테이블의 DB 제약(spec 2.1, R8). 가입의 중복 판정은 DB 유니크 제약이 한다(결정 0271). 응용 코드가 아니라 DB 제약으로 막히는지
 * SQL로 직접 넣어 확인한다.
 */
class UserSchemaTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"Kim", "kim", "KIM", "kIM"})
    @DisplayName("R8: 닉네임은 DB에서 대소문자를 무시하고 유일하다(Kim이 있으면 kim·KIM도 넣을 수 없다)")
    void nicknameIsUniqueIgnoringCase(String sameIgnoringCase) {
        insert("alice", "Kim");

        assertThatThrownBy(() -> insert("bob", sameIgnoringCase))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_users_nickname_lower");
    }

    @Test
    @DisplayName("아이디는 DB에서 유일하다(대소문자는 구분한다. 대문자 아이디는 가입 규칙이 막는다)")
    void usernameIsUnique() {
        insert("alice", "관객");

        assertThatThrownBy(() -> insert("alice", "다른관객"))
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageContaining("uk_users_username");
    }

    @Test
    @DisplayName("닉네임이 다르면 아이디가 달라도 넣을 수 있고, 닉네임은 입력한 대소문자 그대로 남는다")
    void differentNicknames() {
        insert("alice", "Kim");
        assertThatCode(() -> insert("bob", "Lee")).doesNotThrowAnyException();

        assertThat(jdbcTemplate.queryForList("SELECT nickname FROM users ORDER BY id", String.class)).containsExactly("Kim", "Lee");
    }

    @Test
    @DisplayName("닉네임은 10자까지 저장된다(규칙의 최대 길이). 한글도 한 글자로 센다")
    void nicknameLength() {
        assertThatCode(() -> insert("alice", "가나다라마바사아자차")).doesNotThrowAnyException();
        assertThatThrownBy(() -> insert("bob", "가나다라마바사아자차카")).isInstanceOf(RuntimeException.class);
    }

    private void insert(String username, String nickname) {
        jdbcTemplate.update("INSERT INTO users (username, password_hash, nickname) VALUES (?, '{noop}password', ?)", username, nickname);
    }
}
