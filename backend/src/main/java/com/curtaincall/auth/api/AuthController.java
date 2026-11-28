package com.curtaincall.auth.api;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.auth.application.LoginService;
import com.curtaincall.auth.application.SignupService;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final LoginService loginService;
    private final SignupService signupService;

    public AuthController(LoginService loginService, SignupService signupService) {
        this.loginService = loginService;
        this.signupService = signupService;
    }

    /** spec 6.1. 오류 순서: 400 INVALID_INPUT(검증) → 401 INVALID_CREDENTIALS. */
    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        return LoginResponse.from(loginService.login(request.username(), request.password()));
    }

    /**
     * spec 6.11. 가입하면 곧바로 로그인된 상태가 되도록 로그인 응답과 같은 모양을 201로 준다.
     * 오류 순서: 400 INVALID_INPUT → 409 USERNAME_TAKEN → 409 NICKNAME_TAKEN(R8).
     */
    @PostMapping(path = "/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public LoginResponse signup(@RequestBody SignupRequest request) {
        return LoginResponse.from(signupService.signup(request.username(), request.password(), request.nickname()));
    }
}
