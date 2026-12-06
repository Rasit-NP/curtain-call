package com.curtaincall.common.api;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * 기능 코드가 오류 코드 표의 오류를 알릴 때 던진다. 공통 처리기가 code의 상태와 code로 응답한다.
 * detail을 주지 않으면 {@link ErrorCode#defaultDetail()}을 쓴다.
 *
 * <p>오류마다 정해진 덧붙임 항목(예: 입장 처리의 {@code performance}, {@code checkedInAt}, spec 6.18)은 {@link #withProperty}로 더한다.
 * 공통 처리기가 ProblemDetail의 속성으로 code 옆에 둔다. 메시지(detail)에는 요청 값을 넣지 않는다(입장 코드 같은 값이 로그에 남지 않게, spec 2.7).
 */
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final Map<String, Object> properties = new LinkedHashMap<>();

    public ApiException(ErrorCode errorCode) {
        this(errorCode, errorCode.defaultDetail());
    }

    public ApiException(ErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
    }

    /** 원인 예외를 함께 남긴다. 응답에는 넣지 않고, 500이면 로그에 원인까지 남는다. */
    public ApiException(ErrorCode errorCode, @Nullable Throwable cause) {
        super(errorCode.defaultDetail(), cause);
        this.errorCode = errorCode;
    }

    public ErrorCode errorCode() {
        return errorCode;
    }

    /** 응답에 덧붙임 항목 하나를 더하고 이 예외를 돌려준다. 이름은 code·status·detail 같은 ProblemDetail의 항목과 겹치지 않게 짓는다. */
    public ApiException withProperty(String name, Object value) {
        properties.put(Objects.requireNonNull(name), Objects.requireNonNull(value));
        return this;
    }

    /** 덧붙임 항목(더한 순서). */
    public Map<String, Object> properties() {
        return Collections.unmodifiableMap(properties);
    }
}
