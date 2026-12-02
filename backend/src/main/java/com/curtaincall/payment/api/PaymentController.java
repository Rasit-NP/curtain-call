package com.curtaincall.payment.api;

import java.util.Objects;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.auth.api.CurrentUserId;
import com.curtaincall.payment.application.PaymentService;
import com.curtaincall.payment.domain.StoredResponse;

import jakarta.validation.Valid;

/**
 * 결제(spec 6.7): 결제 준비와 결제 승인. 로그인이 필요한 경로다(보안 설정은 SecurityConfig, R6). 요청 헤더 {@code Idempotency-Key}는 읽지 않는다
 * (있어도 쓰지 않는다, 결정 0570). 결제 승인의 멱등 키는 결제 준비가 만든 주문 번호다(R5, spec 6.7.1).
 */
@RestController
@RequestMapping("/api/payments")
public class PaymentController {

    private final PaymentService paymentService;
    private final StoredPaymentResponses storedResponses;

    public PaymentController(PaymentService paymentService, StoredPaymentResponses storedResponses) {
        this.paymentService = paymentService;
        this.storedResponses = storedResponses;
    }

    /**
     * spec 6.7 결제 준비. 오류 순서: 401 AUTH_REQUIRED(보안 설정) → 400 INVALID_INPUT(본문 검증) → 404 NOT_FOUND → 409 PERFORMANCE_STARTED(R7)
     * → 409 HOLD_EXPIRED(R4). 오류면 결제 행을 만들지 않고, 응답을 저장하지 않는다.
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PreparePaymentResponse prepare(@CurrentUserId long userId, @Valid @RequestBody PreparePaymentRequest request) {
        return PreparePaymentResponse.from(paymentService.prepare(userId, Objects.requireNonNull(request.holdId())));
    }

    /**
     * spec 6.7 결제 승인. 오류 순서: 401 AUTH_REQUIRED(보안 설정) → 400 INVALID_INPUT(본문 검증) → 3번 저장한 응답(같은 주문에 다른 결제 키·금액은 400)
     * → 404 NOT_FOUND → 409 PERFORMANCE_STARTED(R7) → 409 HOLD_EXPIRED(R4) → 400 INVALID_INPUT(금액 불일치) → 402 PAYMENT_FAILED
     * → 502 PAYMENT_GATEWAY_ERROR(서비스의 결과).
     *
     * <p>서비스는 처리한 결과(201, 402, 404, 409)를 저장할 응답으로 바꿔 그 주문의 결제 행에 저장하고 커밋한다(R5, spec 6.7.1). 응답은 커밋한 뒤 그 저장한
     * 응답으로 만든다. 같은 주문 번호로 다시 보낸 요청이 같은 경로를 지나므로 응답이 같다. 오류 응답은 공통 처리기가 만든다.
     */
    @PostMapping(path = "/confirm", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    public PaymentResponse confirm(@CurrentUserId long userId, @Valid @RequestBody ConfirmPaymentRequest request) {
        StoredResponse stored = paymentService.confirm(userId, Objects.requireNonNull(request.orderId()),
                Objects.requireNonNull(request.paymentKey()), Objects.requireNonNull(request.amount()), storedResponses::toStored);
        return storedResponses.respond(stored);
    }
}
