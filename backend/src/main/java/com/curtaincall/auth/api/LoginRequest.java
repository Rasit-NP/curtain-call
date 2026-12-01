package com.curtaincall.auth.api;

import com.curtaincall.common.api.StrictStringDeserializer;

import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * spec 6.1 요청. 없거나 비었거나 공백뿐이거나 문자열이 아니면 400 INVALID_INPUT. 문자열이 아닌 값(숫자·불리언·배열·객체)은 본문을 읽을 때
 * {@link StrictStringDeserializer}가 거절하므로, 숫자 비밀번호를 문자열로 바꿔 비교하지 않는다(결정 0540·0541).
 */
public record LoginRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class) @NotBlank String username,
        @JsonDeserialize(using = StrictStringDeserializer.class) @NotBlank String password) {
}
