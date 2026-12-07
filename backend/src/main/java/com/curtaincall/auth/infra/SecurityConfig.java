package com.curtaincall.auth.infra;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import com.curtaincall.staff.infra.StaffAuthorization;
import com.curtaincall.staff.infra.StaffForbiddenHandler;

import jakarta.servlet.DispatcherType;

/**
 * 보안 설정(spec 3.1, 4, 6.9, R6). 인증 필터를 직접 만들지 않고 OAuth2 Resource Server의 JWT 지원을 쓴다.
 *
 * <ul>
 *   <li>인증 없이 열리는 경로: POST /api/auth/login, POST /api/auth/signup, GET /api/performances/**(대기열 /api/performances/{id}/queue는 빼고), GET /api/works, GET /actuator/health.
 *       GET /api/works는 목록 경로 하나만 연다(그 아래 경로는 없고, 열지 않는다. 결정 0332).
 *       e2e 프로필에서만 POST /api/test-support/reset도 연다. 나머지는 모두 인증이 필요하다.</li>
 *   <li>직원 권한(R6·R15, spec 3.4, 결정 0710): /api/staff/**는 직원만, 줄 서기·순서 확인·나가기(대기열 경로), 선점(POST /api/holds), 결제 준비·승인(POST /api/payments,
 *       POST /api/payments/confirm)은 직원이 아닌 사용자만 지난다({@link StaffAuthorization}). 로그인한 사용자가 거절되면 {@link StaffForbiddenHandler}가 403 FORBIDDEN이다.
 *       컨트롤러에 닿기 전이라 401 다음, 입력 검사(400) 앞이다. e2e 프로필에서만 POST /api/test-support/check-in-performance도 토큰 없이 연다.</li>
 *   <li>토큰이 없거나 잘못되면(공개 경로에 잘못된 토큰을 붙인 경우 포함) {@link AuthRequiredEntryPoint}가 401 AUTH_REQUIRED.</li>
 *   <li>세션을 만들지 않고(STATELESS) CSRF를 끈다. 쿠키로 인증하지 않는다.</li>
 *   <li>서블릿 컨테이너의 오류 전달(ERROR 디스패치, /error)은 인증 검사 없이 지나게 한다. 막으면 공개 경로에서 난
 *       400·500 같은 오류가 /error에서 401로 바뀐다. 오류 형식은 common.api.ProblemErrorController가 맞춘다.</li>
 * </ul>
 *
 * <p>main에 병합된 뒤 이 설정을 바꿔야 하면 사람에게 넘긴다(결정 0010).
 */
@Configuration(proxyBeanMethods = false)
public class SecurityConfig {

    static final String E2E_RESET_PATH = "/api/test-support/reset";
    static final String QUEUE_PATH = "/api/performances/*/queue";
    static final String E2E_CHECK_IN_PERFORMANCE_PATH = "/api/test-support/check-in-performance";
    static final String STAFF_PATHS = "/api/staff/**";

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, AuthRequiredEntryPoint entryPoint, StaffAuthorization staff,
            StaffForbiddenHandler forbidden, Environment environment) throws Exception {
        boolean e2e = environment.acceptsProfiles(Profiles.of("e2e"));
        http
                .csrf(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll();
                    auth.requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/signup").permitAll();
                    // 직원 권한(spec 3.4): 입장 처리는 직원만, 예매(줄 서기·선점·결제)는 직원이 아닌 사용자만. 로그인하지 않았으면 401이다.
                    auth.requestMatchers(STAFF_PATHS).access(staff.staffOnly());
                    // 대기열(spec 6.17, R6)은 GET도 로그인이 필요하다. 아래 공개 경로 GET /api/performances/**보다 먼저 둔다.
                    auth.requestMatchers(QUEUE_PATH).access(staff.membersOnly());
                    auth.requestMatchers(HttpMethod.POST, "/api/holds", "/api/payments", "/api/payments/confirm").access(staff.membersOnly());
                    auth.requestMatchers(HttpMethod.GET, "/api/performances/**", "/api/works", "/actuator/health").permitAll();
                    if (e2e) {
                        auth.requestMatchers(HttpMethod.POST, E2E_RESET_PATH, E2E_CHECK_IN_PERFORMANCE_PATH).permitAll();
                    }
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(Customizer.withDefaults())
                        .authenticationEntryPoint(entryPoint)
                        .accessDeniedHandler(forbidden))
                .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint(entryPoint).accessDeniedHandler(forbidden));
        return http.build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }
}
