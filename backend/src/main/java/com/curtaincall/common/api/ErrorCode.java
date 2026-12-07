package com.curtaincall.common.api;

import java.util.Set;

import org.springframework.http.HttpStatus;

/**
 * API 오류 코드. 루트 CLAUDE.md의 'API 오류 코드' 표와 같아야 한다(ErrorCodeTest가 확인).
 */
public enum ErrorCode {
    INVALID_INPUT(HttpStatus.BAD_REQUEST, "요청 형식이 올바르지 않습니다."),
    GIFT_TO_SELF(HttpStatus.BAD_REQUEST, "본인에게는 선물할 수 없습니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),
    AUTH_REQUIRED(HttpStatus.UNAUTHORIZED, "로그인이 필요합니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "이 계정으로는 이용할 수 없는 기능입니다."),
    PAYMENT_FAILED(HttpStatus.PAYMENT_REQUIRED, "결제가 승인되지 않았습니다."),
    REFUND_FAILED(HttpStatus.PAYMENT_REQUIRED, "환불이 승인되지 않았습니다."),
    NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 대상을 찾을 수 없습니다."),
    RECIPIENT_NOT_FOUND(HttpStatus.NOT_FOUND, "이 닉네임의 회원을 찾을 수 없습니다."),
    TICKET_NOT_FOUND(HttpStatus.NOT_FOUND, "확인할 수 없는 표입니다."),
    SEAT_ALREADY_HELD(HttpStatus.CONFLICT, "이미 선점되거나 판매된 좌석입니다."),
    HOLD_LIMIT_EXCEEDED(HttpStatus.CONFLICT, "한 공연에서 최대 4석까지 가질 수 있습니다."),
    HOLD_EXPIRED(HttpStatus.CONFLICT, "선점 시간이 만료되었습니다."),
    PERFORMANCE_STARTED(HttpStatus.CONFLICT, "이미 시작된 공연입니다."),
    CANCEL_DEADLINE_PASSED(HttpStatus.CONFLICT, "공연 시작 20분 전부터는 현장에서만 취소할 수 있습니다."),
    REGIFT_NOT_ALLOWED(HttpStatus.CONFLICT, "선물받은 예매는 다시 선물할 수 없습니다."),
    RESERVATION_CHANGED(HttpStatus.CONFLICT, "예매 내용이 바뀌었습니다. 좌석을 다시 확인해 주세요."),
    SPLIT_GIFT_NOT_ALLOWED(HttpStatus.CONFLICT, "이 예매는 결제 수단 때문에 좌석을 나눠 선물할 수 없어 예매 전체를 선물합니다."),
    USERNAME_TAKEN(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다."),
    NICKNAME_TAKEN(HttpStatus.CONFLICT, "이미 사용 중인 닉네임입니다."),
    ADMISSION_REQUIRED(HttpStatus.CONFLICT, "이 공연에 입장하지 않았습니다. 대기열을 거쳐 입장한 뒤 선점할 수 있습니다."),
    ADMISSION_EXPIRED(HttpStatus.CONFLICT, "입장 시간(5분)이 지났습니다."),
    TICKET_REPLACED(HttpStatus.CONFLICT, "예전 QR 코드입니다. 관객에게 앱에서 티켓을 다시 열어 달라고 해 주세요."),
    TICKET_CANCELED(HttpStatus.CONFLICT, "취소한 예매입니다."),
    WRONG_PERFORMANCE(HttpStatus.CONFLICT, "다른 회차의 표입니다."),
    CHECK_IN_CLOSED(HttpStatus.CONFLICT, "이 회차는 입장 시간이 아닙니다. 회차를 다시 골라 주세요."),
    ALREADY_CHECKED_IN(HttpStatus.CONFLICT, "이미 입장한 표입니다."),
    RESERVATION_CHECKED_IN(HttpStatus.CONFLICT, "입장한 예매는 취소하거나 선물할 수 없습니다."),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다."),
    PAYMENT_GATEWAY_ERROR(HttpStatus.BAD_GATEWAY, "결제 서비스에서 응답을 받지 못했습니다."),
    CONNECTION_LIMIT_EXCEEDED(HttpStatus.SERVICE_UNAVAILABLE, "이 서버의 좌석 알림 연결 수가 한도에 닿았습니다."),
    QUEUE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "대기열에 연결할 수 없습니다.");

    /** 프레임워크·컨테이너가 정한 상태 중 INVALID_INPUT으로 바꾸는 것(spec 3.1: 표에 있는 코드만 쓴다). */
    private static final Set<Integer> INPUT_ERROR_STATUSES = Set.of(
            HttpStatus.BAD_REQUEST.value(),
            HttpStatus.METHOD_NOT_ALLOWED.value(),
            HttpStatus.NOT_ACCEPTABLE.value(),
            HttpStatus.CONTENT_TOO_LARGE.value(),
            HttpStatus.UNSUPPORTED_MEDIA_TYPE.value());

    private final HttpStatus status;
    private final String defaultDetail;

    ErrorCode(HttpStatus status, String defaultDetail) {
        this.status = status;
        this.defaultDetail = defaultDetail;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultDetail() {
        return defaultDetail;
    }

    /**
     * 코드 없이 상태만 정해진 오류(Spring MVC 예외, 서블릿 컨테이너의 오류)의 code.
     * 404는 NOT_FOUND, 입력 오류 상태(400·405·406·413·415)는 INVALID_INPUT, 그 밖은 INTERNAL_ERROR(결정 0012).
     */
    public static ErrorCode forFrameworkStatus(int status) {
        if (status == HttpStatus.NOT_FOUND.value()) {
            return NOT_FOUND;
        }
        if (INPUT_ERROR_STATUSES.contains(status)) {
            return INVALID_INPUT;
        }
        return INTERNAL_ERROR;
    }

    /**
     * 요청이 앱에 닿기 전에 Tomcat이 거부한 오류의 code(결정 0037). 이 단계의 4xx와 501(지원하지 않는 Transfer-Encoding 등)·505
     * (지원하지 않는 HTTP 버전)는 모두 클라이언트가 보낸 요청을 해석할 수 없다는 뜻이라 INVALID_INPUT이다. 404는 NOT_FOUND,
     * 그 밖의 5xx(503 등 서버 사정)는 INTERNAL_ERROR.
     *
     * <p>앱 안의 상태({@link #forFrameworkStatus(int)})와 나눈 이유: 앱 코드가 정한 409·501 같은 상태를 조용히 400으로
     * 바꾸지 않기 위해서다(결정 0012).
     */
    public static ErrorCode forContainerStatus(int status) {
        if (status == HttpStatus.NOT_FOUND.value()) {
            return NOT_FOUND;
        }
        if ((status >= 400 && status < 500)
                || status == HttpStatus.NOT_IMPLEMENTED.value()
                || status == HttpStatus.HTTP_VERSION_NOT_SUPPORTED.value()) {
            return INVALID_INPUT;
        }
        return INTERNAL_ERROR;
    }
}
