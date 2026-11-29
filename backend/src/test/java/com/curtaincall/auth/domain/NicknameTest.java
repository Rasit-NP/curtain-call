package com.curtaincall.auth.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.text.Normalizer;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * 닉네임 규칙(spec 6.11의 {@code nickname}, 결정 0270) 한 곳. 회원가입({@link NewAccount})과 예매 선물의 받는 사람 닉네임(spec 6.15, R10)이 함께 쓴다.
 * 경계값 전체는 {@code NewAccountTest}가 가입 입력으로 본다. 여기서는 규칙이 가입 밖에서도 같고 NFC로 바꾼 값을 준다는 것을 본다.
 */
class NicknameTest {

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"관객", "가나다라마바사아자차", "Bob", "bob", "ab", "12", "김Kim2"})
    @DisplayName("R10: 받는 사람 닉네임도 가입 닉네임 규칙(완성형 한글·영문 대소문자·숫자 2~10자)으로 받고, 대소문자는 입력한 그대로 둔다")
    void validNicknames(String nickname) {
        assertThat(Nickname.parse(nickname)).contains(nickname);
    }

    @ParameterizedTest(name = "\"{0}\"")
    @ValueSource(strings = {"관", "가나다라마바사아자차카", "", "관 객", " 관객", "ㄱㄴ", "관객!", "kim_lee", "ｋｉｍ"})
    @DisplayName("R10: 받는 사람 닉네임이 1자·11자이거나 공백·자음만·특수문자·그 밖의 문자가 있으면 받지 않는다")
    void invalidNicknames(String nickname) {
        assertThat(Nickname.parse(nickname)).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @DisplayName("닉네임이 없으면 받지 않는다")
    void missingNickname(String nickname) {
        assertThat(Nickname.parse(nickname)).isEmpty();
    }

    @Test
    @DisplayName("R8: 첫가끝 자모로 나눈 한글은 NFC로 바꿔 주고, 글자 수는 바꾼 뒤 센다")
    void normalizesToNfc() {
        assertThat(Nickname.parse(Normalizer.normalize("관객", Normalizer.Form.NFD))).contains("관객");
        assertThat(Nickname.parse(Normalizer.normalize("가나다라마바사아자차", Normalizer.Form.NFD))).contains("가나다라마바사아자차");
        assertThat(Nickname.parse(Normalizer.normalize("가나다라마바사아자차카", Normalizer.Form.NFD))).isEmpty();
    }
}
