package com.curtaincall.auth.application;

/** 로그인(spec 6.1)과 회원가입(spec 6.11)의 결과: 발급한 액세스 토큰과 그 계정의 닉네임, 직원인지(spec 3.4. 회원가입은 늘 false). */
public record SignedIn(AccessToken token, String nickname, boolean staff) {
}
