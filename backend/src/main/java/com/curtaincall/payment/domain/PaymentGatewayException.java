package com.curtaincall.payment.domain;

/**
 * 토스의 결과를 모름(spec 6.7 오류 표 9번, 6.13 오류 표 8번): 토스가 응답하지 않거나(연결 실패, 시간 초과), 토스 쪽 오류(5xx)이거나, 읽을 수 없는 응답이다.
 * 토스에서 처리됐는지 모르므로 서비스는 502 PAYMENT_GATEWAY_ERROR로 끝내고 아무것도 저장하지 않는다. 같은 주문·예매로 다시 보내면 같은 토스 멱등 키라 안전하다.
 *
 * <p>메시지에는 토스의 상태 코드·오류 코드만 담는다. 서버용 키(시크릿 키)와 인증 헤더는 담지 않는다(spec 6.7.5).
 */
public class PaymentGatewayException extends RuntimeException {

    public PaymentGatewayException(String message) {
        super(message);
    }

    public PaymentGatewayException(String message, Throwable cause) {
        super(message, cause);
    }
}
