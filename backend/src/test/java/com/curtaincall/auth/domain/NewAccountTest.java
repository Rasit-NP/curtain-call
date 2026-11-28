package com.curtaincall.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 회원가입 입력 규칙(spec 6.11, Issue #83 '이미 정한 정책'). 규칙에 맞지 않으면 값이 없다(API는 400 INVALID_INPUT).
 *
 * <ul>
 *   <li>아이디: 영문 소문자·숫자·{@code -}·{@code _}로 4~20자, 첫 글자는 영문 소문자. 대문자는 소문자로 바꾸지 않고 거절한다.</li>
 *   <li>비밀번호: 8~64자, 공백을 뺀 ASCII 출력 문자(0x21~0x7E)만. 아이디와 같으면 거절한다.</li>
 *   <li>닉네임: NFC로 바꾼 뒤 완성형 한글(가~힣)·영문 대소문자·숫자로 2~10자.</li>
 * </ul>
 */
class NewAccountTest {

    private static final String USERNAME = "alice";
    private static final String PASSWORD = "password1";
    private static final String NICKNAME = "관객";

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"abcd", "abcdefghijklmnopqrst", "a1-_", "user_01", "kim-2", "a000"})
    @DisplayName("아이디는 영문 소문자로 시작하고 영문 소문자·숫자·-·_로 4자(최소)~20자(최대)면 받는다")
    void validUsernames(String username) {
        assertThat(parse(username, PASSWORD, NICKNAME)).hasValueSatisfying(account -> assertThat(account.username()).isEqualTo(username));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "abc", // 3자
            "abcdefghijklmnopqrstu", // 21자
            "", "Alice", "aliCe", "ALICE", // 대문자는 소문자로 바꾸지 않고 거절
            "1abc", "-abc", "_abc", // 첫 글자가 영문 소문자가 아님
            "ali ce", " alice", "alice ", "alice\t", "alice\n", // 공백
            "ali.ce", "ali@ce", "앨리스abc", "alicé", "ａｌｉｃｅ", // 그 밖의 문자
    })
    @DisplayName("아이디가 3자·21자이거나, 대문자·공백·그 밖의 문자가 있거나, 첫 글자가 영문 소문자가 아니면 거절한다")
    void invalidUsernames(String username) {
        assertThat(parse(username, PASSWORD, NICKNAME)).isEmpty();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "abcdefgh", // 8자
            "0123456789012345678901234567890123456789012345678901234567890123", // 64자
            "!\"#$%&'()*+,-./0123456789:;<=>?@AZ[\\]^_`az{|}~", // 0x21~0x7E의 양 끝과 기호
            "12345678", "PASSWORD",
    })
    @DisplayName("비밀번호는 공백을 뺀 ASCII 출력 문자(0x21~0x7E)로 8자(최소)~64자(최대)면 받고 문자 종류 조합은 보지 않는다")
    void validPasswords(String password) {
        assertThat(parse(USERNAME, password, NICKNAME)).hasValueSatisfying(account -> assertThat(account.password()).isEqualTo(password));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "abcdefg", // 7자
            "01234567890123456789012345678901234567890123456789012345678901234", // 65자
            "", "pass word", " password", "password ", "pass\tword", "password\n", // 공백·제어 문자
            "ㅔㅁㄴㄴㅈㅐㄱㅇ", "비밀번호비밀번호", "passwörd", "password\u007F", "ｐａｓｓｗｏｒｄ", // ASCII 출력 문자가 아님
    })
    @DisplayName("비밀번호가 7자·65자이거나, 공백·한글·ASCII 밖 문자·제어 문자가 있으면 거절한다")
    void invalidPasswords(String password) {
        assertThat(parse(USERNAME, password, NICKNAME)).isEmpty();
    }

    @Test
    @DisplayName("아이디와 같은 비밀번호는 거절하고, 한 글자라도 다르면 받는다")
    void passwordSameAsUsername() {
        assertThat(parse("alice123", "alice123", NICKNAME)).isEmpty();
        assertThat(parse("alice1234", "alice1234", NICKNAME)).isEmpty();
        assertThat(parse("alice123", "alice1234", NICKNAME)).isPresent();
        assertThat(parse("alice123", "Alice123", NICKNAME)).isPresent();
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"관객", "가나다라마바사아자차", "Kim", "kim", "KIM", "ab", "a1", "12", "김Kim2", "힣가", "AbCdEfGhIj"})
    @DisplayName("닉네임은 완성형 한글(가~힣)·영문 대소문자·숫자로 2자(최소)~10자(최대)면 받고, 대소문자는 입력한 그대로 둔다")
    void validNicknames(String nickname) {
        assertThat(parse(USERNAME, PASSWORD, nickname)).hasValueSatisfying(account -> assertThat(account.nickname()).isEqualTo(nickname));
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {
            "관", "a", // 1자
            "가나다라마바사아자차카", "abcdefghijk", // 11자
            "", "관 객", " 관객", "관객 ", "관객\t", // 공백
            "ㄱㄴ", "ㅏㅑ", "관ㄱ", "ㄱ", // 자음이나 모음만 있는 글자(호환용 자모)
            "관객!", "kim_lee", "kim-lee", "kim.lee", "😀관객", "ｋｉｍ", "１２", "漢字", // 특수문자와 그 밖의 문자
    })
    @DisplayName("닉네임이 1자·11자이거나, 공백·자음이나 모음만 있는 글자·특수문자·그 밖의 문자가 있으면 거절한다")
    void invalidNicknames(String nickname) {
        assertThat(parse(USERNAME, PASSWORD, nickname)).isEmpty();
    }

    @Test
    @DisplayName("R8: NFC가 아닌 형태(첫가끝 자모로 나눈 한글)의 닉네임은 NFC로 바꿔 받는다. 같은 닉네임 판정과 저장은 이 값으로 한다")
    void nicknameIsNormalizedToNfc() {
        String decomposed = Normalizer.normalize("관객", Normalizer.Form.NFD);
        assertThat(decomposed).isNotEqualTo("관객").hasSize(6);

        assertThat(parse(USERNAME, PASSWORD, decomposed)).hasValueSatisfying(account -> assertThat(account.nickname()).isEqualTo("관객"));
    }

    @Test
    @DisplayName("글자 수는 NFC로 바꾼 뒤 센다: 나눈 형태로 보낸 10자(자모 20개)는 받고 11자는 거절한다")
    void nicknameLengthIsCountedAfterNfc() {
        String ten = Normalizer.normalize("가나다라마바사아자차", Normalizer.Form.NFD);
        String eleven = Normalizer.normalize("가나다라마바사아자차카", Normalizer.Form.NFD);

        assertThat(parse(USERNAME, PASSWORD, ten)).isPresent();
        assertThat(parse(USERNAME, PASSWORD, eleven)).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @DisplayName("아이디·비밀번호·닉네임 중 하나라도 없으면 거절한다")
    void missingFields(String missing) {
        assertThat(parse(missing, PASSWORD, NICKNAME)).isEmpty();
        assertThat(parse(USERNAME, missing, NICKNAME)).isEmpty();
        assertThat(parse(USERNAME, PASSWORD, missing)).isEmpty();
    }

    private static Optional<NewAccount> parse(String username, String password, String nickname) {
        return NewAccount.parse(username, password, nickname);
    }
}
