package com.curtaincall.staff.infra;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import com.curtaincall.staff.domain.StaffMemberRepository;

/**
 * 직원 권한의 인가 규칙(R6, spec 3.4). 직원 표는 스프링 없이 가짜 저장소로 바꿔 끼운다(결정 0204: 보안 설정에서만 도는 코드를 PIT가 단위 테스트로도 재게).
 * 401·403의 응답 모양과 순서는 통합 테스트(StaffAuthorizationApiTest)가 본다.
 */
class StaffAuthorizationTest {

    private static final long STAFF = 41L;
    private static final long MEMBER = 42L;

    private final StaffAuthorization authorization = new StaffAuthorization(staffRepository(Set.of(STAFF)));

    @Test
    @DisplayName("R6: 직원만 허락은 직원 토큰만 통과시키고, 회원·익명·인증 없음은 거절한다")
    void staffOnly() {
        assertThat(authorization.staffOnly().authorize(() -> token(STAFF), null).isGranted()).isTrue();
        assertThat(authorization.staffOnly().authorize(() -> token(MEMBER), null).isGranted()).isFalse();
        assertThat(authorization.staffOnly().authorize(StaffAuthorizationTest::anonymous, null).isGranted()).isFalse();
        assertThat(authorization.staffOnly().authorize(() -> null, null).isGranted()).isFalse();
    }

    @Test
    @DisplayName("R6: 회원만 허락은 직원이 아닌 로그인 사용자만 통과시키고, 직원·익명·인증 없음은 거절한다")
    void membersOnly() {
        assertThat(authorization.membersOnly().authorize(() -> token(MEMBER), null).isGranted()).isTrue();
        assertThat(authorization.membersOnly().authorize(() -> token(STAFF), null).isGranted()).isFalse();
        assertThat(authorization.membersOnly().authorize(StaffAuthorizationTest::anonymous, null).isGranted()).isFalse();
        assertThat(authorization.membersOnly().authorize(() -> null, null).isGranted()).isFalse();
    }

    @Test
    @DisplayName("R6: 토큰의 사용자 id는 JWT의 sub를 숫자로 읽은 값이고, 익명·인증되지 않음·JWT가 아님·sub가 없거나 숫자가 아니면 없다")
    void userIdOf() {
        assertThat(StaffAuthorization.userIdOf(token(STAFF))).isEqualTo(STAFF);
        assertThat(StaffAuthorization.userIdOf(null)).isNull();
        assertThat(StaffAuthorization.userIdOf(anonymous())).isNull();
        TestingAuthenticationToken notJwt = new TestingAuthenticationToken("41", "pw", "ROLE_USER");
        assertThat(StaffAuthorization.userIdOf(notJwt)).isNull();
        JwtAuthenticationToken unauthenticated = new JwtAuthenticationToken(jwt("41"));
        unauthenticated.setAuthenticated(false);
        assertThat(StaffAuthorization.userIdOf(unauthenticated)).isNull();
        assertThat(StaffAuthorization.userIdOf(new JwtAuthenticationToken(jwt("abc"), List.of()))).isNull();
        Jwt noSubject = Jwt.withTokenValue("t").header("alg", "HS256").claim("scope", "x")
                .issuedAt(Instant.parse("2026-12-01T10:00:00Z")).expiresAt(Instant.parse("2026-12-01T11:00:00Z")).build();
        assertThat(StaffAuthorization.userIdOf(new JwtAuthenticationToken(noSubject, List.of()))).isNull();
    }

    private static Authentication token(long userId) {
        return new JwtAuthenticationToken(jwt(String.valueOf(userId)), List.of());
    }

    private static Jwt jwt(String subject) {
        return Jwt.withTokenValue("t").header("alg", "HS256").subject(subject)
                .issuedAt(Instant.parse("2026-12-01T10:00:00Z")).expiresAt(Instant.parse("2026-12-01T11:00:00Z")).build();
    }

    private static Authentication anonymous() {
        return new AnonymousAuthenticationToken("key", "anonymousUser", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"));
    }

    /** 직원 id 집합만 아는 가짜 직원 표. isStaff만 쓴다(existsById). */
    private static StaffMemberRepository staffRepository(Set<Long> staff) {
        return (StaffMemberRepository) java.lang.reflect.Proxy.newProxyInstance(StaffAuthorizationTest.class.getClassLoader(),
                new Class<?>[] {StaffMemberRepository.class}, (proxy, method, args) -> {
                    if (method.isDefault()) {
                        return java.lang.reflect.InvocationHandler.invokeDefault(proxy, method, args);
                    }
                    if (method.getName().equals("existsById")) {
                        return staff.contains((Long) args[0]);
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
    }
}
