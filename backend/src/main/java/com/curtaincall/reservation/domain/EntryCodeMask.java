package com.curtaincall.reservation.domain;

import org.jspecify.annotations.Nullable;

/**
 * 로그에 남을 수 있는 문자열(요청·응답 DTO의 {@code toString()})에서 입장 코드를 가린다(R14, spec 2.7). 입장 코드는 들고 있으면 입장할 수 있는 값이다.
 * 우리가 만든 모양이면 앞의 {@code CC1-}만 남기고, 다른 글자(지어낸 값)는 아무것도 남기지 않는다. 길이도 남기지 않는다.
 */
public final class EntryCodeMask {

    static final String PREFIX = "CC1-";
    private static final String HIDDEN = "…";

    private EntryCodeMask() {
    }

    public static String mask(@Nullable String entryCode) {
        if (entryCode == null) {
            return "null";
        }
        return entryCode.startsWith(PREFIX) ? PREFIX + HIDDEN : HIDDEN;
    }
}
