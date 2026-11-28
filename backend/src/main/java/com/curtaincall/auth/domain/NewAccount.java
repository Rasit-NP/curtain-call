package com.curtaincall.auth.domain;

import java.text.Normalizer;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * 회원가입 입력(spec 6.11, 결정 0270). 규칙에 맞는 값만 만들 수 있다. 맞지 않으면 API는 400 INVALID_INPUT이다.
 *
 * <ul>
 *   <li>아이디: 영문 소문자·숫자·{@code -}·{@code _}로 4~20자, 첫 글자는 영문 소문자. 대문자가 섞이면 소문자로 바꾸지 않고 거절한다.</li>
 *   <li>비밀번호: 8~64자, 공백을 뺀 ASCII 출력 문자(0x21~0x7E)만. 문자 종류 조합은 강제하지 않는다. 아이디와 같으면 거절한다.
 *       ASCII 64자는 BCrypt가 쓰는 72바이트 안이다.</li>
 *   <li>닉네임: 한글을 표준 형태(NFC)로 바꾼 뒤 완성형 한글(가~힣)·영문 대소문자·숫자로 2~10자. 자음이나 모음만 있는 글자(호환용 자모)는
 *       NFC로 합쳐지지 않으므로 거절된다. {@link #nickname()}은 NFC로 바꾼 값이고, 저장과 같은 닉네임 판정(R8)은 이 값으로 한다.
 *       대소문자는 입력한 그대로 둔다. 대소문자를 무시하는 중복 판정은 DB가 한다(V7의 {@code lower(nickname)} 유니크 인덱스).</li>
 * </ul>
 *
 * <p>공백을 잘라 내거나 다른 문자로 바꿔 받지 않는다. 화면이 같은 규칙을 먼저 검사하고, 서버 검사는 마지막 방어선이다.
 */
public final class NewAccount {

    private static final Pattern USERNAME = Pattern.compile("[a-z][a-z0-9_-]{3,19}");
    private static final Pattern PASSWORD = Pattern.compile("[\\x21-\\x7E]{8,64}");
    private static final Pattern NICKNAME = Pattern.compile("[가-힣A-Za-z0-9]{2,10}");

    private final String username;
    private final String password;
    private final String nickname;

    private NewAccount(String username, String password, String nickname) {
        this.username = username;
        this.password = password;
        this.nickname = nickname;
    }

    /** 규칙에 맞으면 값(닉네임은 NFC), 하나라도 없거나 맞지 않으면 빈 값. */
    public static Optional<NewAccount> parse(@Nullable String username, @Nullable String password, @Nullable String nickname) {
        if (username == null || password == null || nickname == null) {
            return Optional.empty();
        }
        String normalizedNickname = Normalizer.normalize(nickname, Normalizer.Form.NFC);
        if (!USERNAME.matcher(username).matches()
                || !PASSWORD.matcher(password).matches()
                || password.equals(username)
                || !NICKNAME.matcher(normalizedNickname).matches()) {
            return Optional.empty();
        }
        return Optional.of(new NewAccount(username, password, normalizedNickname));
    }

    public String username() {
        return username;
    }

    /** 해시하기 전의 비밀번호. 저장하지 않는다. */
    public String password() {
        return password;
    }

    /** NFC로 바꾼 닉네임. 대소문자는 입력한 그대로다. */
    public String nickname() {
        return nickname;
    }
}
