package com.curtaincall.staff.infra;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.AuthenticationTrustResolver;
import org.springframework.security.authentication.AuthenticationTrustResolverImpl;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

import com.curtaincall.staff.domain.StaffMemberRepository;

/**
 * 직원 권한의 인가 규칙(R6·R15, spec 3.4, 결정 0702의 6번·0710). 보안 설정(SecurityConfig)이 경로마다 건다.
 *
 * <ul>
 *   <li>{@link #staffOnly()}: 직원만(/api/staff/**). 로그인한 회원은 403 FORBIDDEN이다.</li>
 *   <li>{@link #membersOnly()}: 직원이 아닌 로그인 사용자만(줄 서기·순서 확인·나가기, 선점, 결제 준비·승인). 직원은 403 FORBIDDEN이다.</li>
 * </ul>
 *
 * <p>둘 다 로그인하지 않았으면(익명) 거절하고, 보안 설정의 예외 처리가 익명의 거절을 401 AUTH_REQUIRED로, 로그인한 사용자의 거절을 403 FORBIDDEN({@link StaffForbiddenHandler})으로 바꾼다.
 * 그래서 순서는 401 → 403 → (컨트롤러의) 400이다. 요청이 컨트롤러에 닿기 전에 끝나므로 직원의 줄 서기·선점·결제는 Redis·토스를 부르지 않는다.
 *
 * <p>직원인지는 액세스 토큰에 담지 않고 요청마다 토큰의 사용자 id(sub)로 직원 표를 읽는다(잠그지 않는다). 직원 행을 더하거나 지우면 다음 요청부터 바로 반영된다.
 */
@Component
public class StaffAuthorization {

    private static final AuthenticationTrustResolver TRUST = new AuthenticationTrustResolverImpl();

    private final StaffMemberRepository staffMembers;

    public StaffAuthorization(StaffMemberRepository staffMembers) {
        this.staffMembers = staffMembers;
    }

    /** 직원만 지나게 한다. */
    public AuthorizationManager<RequestAuthorizationContext> staffOnly() {
        return (authentication, context) -> decide(authentication, true);
    }

    /** 직원이 아닌 로그인 사용자만 지나게 한다. */
    public AuthorizationManager<RequestAuthorizationContext> membersOnly() {
        return (authentication, context) -> decide(authentication, false);
    }

    private AuthorizationDecision decide(Supplier<? extends @Nullable Authentication> supplier, boolean staffWanted) {
        Long userId = userIdOf(supplier.get());
        if (userId == null) {
            return new AuthorizationDecision(false);
        }
        return new AuthorizationDecision(staffMembers.isStaff(userId) == staffWanted);
    }

    /** 로그인한 사용자(액세스 토큰)의 id. 익명이거나 토큰이 아니거나 sub가 수가 아니면 null(거절, 익명이면 401). */
    static @Nullable Long userIdOf(@Nullable Authentication authentication) {
        if (authentication == null || TRUST.isAnonymous(authentication) || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof Jwt jwt) || jwt.getSubject() == null) {
            return null;
        }
        try {
            return Long.parseLong(jwt.getSubject());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
