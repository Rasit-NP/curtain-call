package com.curtaincall.common.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.BindException;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;

/**
 * 요청 오류 로그의 요약(Issue #175, spec 2.7). 검증 실패의 프레임워크 메시지에는 거절된 값이 들어 있어, 입장 코드·비밀번호가 로그에 남지 않게 항목 이름만 남긴다.
 */
class RequestErrorLogSummaryTest {

    @Test
    @DisplayName("검증 실패는 거절된 값 없이 항목 이름(필드, 객체 단위 검사)만 요약한다")
    void bindErrorsKeepOnlyFieldNames() {
        BeanPropertyBindingResult result = new BeanPropertyBindingResult(new Object(), "checkInRequest");
        result.addError(new FieldError("checkInRequest", "entryCode", "CC1-SECRETSECRET", false, null, null, "too long"));
        result.addError(new ObjectError("checkInRequest", "exactly one"));

        String summary = GlobalExceptionHandler.summary(new BindException(result));

        assertThat(summary).isEqualTo("검증 실패 [entryCode, checkInRequest]").doesNotContain("SECRET");
    }

    @Test
    @DisplayName("검증 실패가 아닌 요청 오류는 예외 메시지를 그대로 요약한다")
    void otherErrorsKeepMessage() {
        assertThat(GlobalExceptionHandler.summary(new ApiException(ErrorCode.TICKET_NOT_FOUND))).isEqualTo("확인할 수 없는 표입니다.");
        assertThat(GlobalExceptionHandler.summary(new IllegalStateException())).isEqualTo("null");
    }
}
