package com.curtaincall.auth.api;

import org.jspecify.annotations.Nullable;

import com.curtaincall.common.api.StrictStringDeserializer;

import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * spec 6.11 요청. 비밀번호 확인 칸은 화면에서만 비교하고 보내지 않는다. 항목이 없거나(null 포함) 문자열이 아니거나 규칙에 맞지 않으면 400 INVALID_INPUT이다.
 * 규칙은 {@link com.curtaincall.auth.domain.NewAccount} 한곳에서 검사하고, 문자열이 아닌 값(숫자·불리언·배열·객체)은 본문을 읽을 때
 * {@link StrictStringDeserializer}가 거절한다(결정 0540·0541). 그래서 이미 있는 아이디·닉네임을 숫자·불리언으로 보내도 409가 아니라 400이다.
 */
public record SignupRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class) @Nullable String username,
        @JsonDeserialize(using = StrictStringDeserializer.class) @Nullable String password,
        @JsonDeserialize(using = StrictStringDeserializer.class) @Nullable String nickname) {
}
