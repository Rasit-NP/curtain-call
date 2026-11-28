package com.curtaincall.auth.api;

import org.jspecify.annotations.Nullable;

/**
 * spec 6.11 요청. 비밀번호 확인 칸은 화면에서만 비교하고 보내지 않는다. 항목이 없거나 규칙에 맞지 않으면 400 INVALID_INPUT이고,
 * 규칙은 {@link com.curtaincall.auth.domain.NewAccount} 한곳에서 검사한다.
 */
public record SignupRequest(@Nullable String username, @Nullable String password, @Nullable String nickname) {
}
