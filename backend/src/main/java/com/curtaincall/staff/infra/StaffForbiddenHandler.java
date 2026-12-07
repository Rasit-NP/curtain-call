package com.curtaincall.staff.infra;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerExceptionResolver;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * 로그인한 사용자가 직원 권한 규칙({@link StaffAuthorization})에 거절되면 403 FORBIDDEN(spec 3.4). 직원이 아닌 사용자의 /api/staff/**와
 * 직원의 줄 서기·순서 확인·나가기·선점·결제 준비·승인이다. 로그인하지 않은 거절은 보안 설정이 401 AUTH_REQUIRED로 보낸다(AuthRequiredEntryPoint).
 *
 * <p>응답 본문은 공통 처리기(GlobalExceptionHandler)가 만들도록 MVC의 예외 처리기에 넘긴다(AuthRequiredEntryPoint와 같은 방법).
 */
@Component
public class StaffForbiddenHandler implements AccessDeniedHandler {

    private static final Logger log = LoggerFactory.getLogger(StaffForbiddenHandler.class);

    private final HandlerExceptionResolver exceptionResolver;

    public StaffForbiddenHandler(@Qualifier("handlerExceptionResolver") HandlerExceptionResolver exceptionResolver) {
        this.exceptionResolver = exceptionResolver;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) {
        log.debug("권한 없음: {} {}", request.getMethod(), request.getRequestURI());
        exceptionResolver.resolveException(request, response, null, new ApiException(ErrorCode.FORBIDDEN));
    }
}
