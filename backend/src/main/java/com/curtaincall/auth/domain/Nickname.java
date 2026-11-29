package com.curtaincall.auth.domain;

import java.text.Normalizer;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * 닉네임 규칙(spec 6.11의 {@code nickname}, 결정 0270) 한 곳. 회원가입({@link NewAccount})과 예매 선물의 받는 사람 닉네임(spec 6.15, R10)이 함께 쓴다.
 *
 * <p>한글을 표준 형태(NFC)로 바꾼 뒤 완성형 한글(가~힣)·영문 대소문자·숫자로 2~10자여야 한다. 자음이나 모음만 있는 글자(호환용 자모)는 NFC로 합쳐지지 않으므로
 * 거절된다. 공백을 잘라 내거나 다른 문자로 바꿔 받지 않는다. 대소문자는 입력한 그대로 둔다. 같은 닉네임 판정(spec 2.2, R8)은 이 값을 대소문자를 무시해 비교한다
 * (DB의 {@code lower(nickname)} 유니크 인덱스와 {@link UserRepository#findByNicknameIgnoringCase}).
 */
public final class Nickname {

    private static final Pattern RULE = Pattern.compile("[가-힣A-Za-z0-9]{2,10}");

    private Nickname() {
    }

    /** 규칙에 맞으면 NFC로 바꾼 닉네임(대소문자는 그대로), 없거나 맞지 않으면 빈 값. */
    public static Optional<String> parse(@Nullable String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String normalized = Normalizer.normalize(raw, Normalizer.Form.NFC);
        return RULE.matcher(normalized).matches() ? Optional.of(normalized) : Optional.empty();
    }
}
