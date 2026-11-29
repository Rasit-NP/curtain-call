package com.curtaincall.reservation.api;

import org.jspecify.annotations.Nullable;

import com.curtaincall.common.api.StrictStringDeserializer;

import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * spec 6.15 요청: {@code {"recipientNickname": "봄날"}}. 항목이 없거나(null 포함) 문자열이 아니거나 닉네임 규칙에 맞지 않으면 400 INVALID_INPUT이다.
 * 규칙은 {@link com.curtaincall.auth.domain.Nickname} 한곳에서 검사하고(회원가입과 같다), 문자열이 아닌 값(숫자·불리언·배열·객체)은 본문을 읽을 때
 * {@link StrictStringDeserializer}가 거절한다.
 */
public record GiftRequest(@JsonDeserialize(using = StrictStringDeserializer.class) @Nullable String recipientNickname) {
}
