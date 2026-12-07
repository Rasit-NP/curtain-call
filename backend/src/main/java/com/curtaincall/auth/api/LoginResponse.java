package com.curtaincall.auth.api;

import com.curtaincall.auth.application.SignedIn;

/** spec 6.1 응답. 회원가입(spec 6.11)도 같은 모양이다. expiresIn은 초 단위, nickname은 그 계정의 닉네임, staff는 직원이면 true다(spec 3.4, 회원가입은 늘 false). */
public record LoginResponse(String accessToken, long expiresIn, String nickname, boolean staff) {

    public static LoginResponse from(SignedIn signedIn) {
        return new LoginResponse(signedIn.token().value(), signedIn.token().expiresInSeconds(), signedIn.nickname(), signedIn.staff());
    }
}
