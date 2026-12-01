package com.curtaincall.payment.api;

import org.jspecify.annotations.Nullable;

import com.curtaincall.common.api.StrictStringDeserializer;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * spec 6.7 결제 승인 요청 {@code {"orderId": "...", "paymentKey": "...", "amount": 60000}}: 토스 결제창이 성공 주소에 붙여 준 값 그대로다.
 * 오류 표 2번(400 INVALID_INPUT)을 여기서 검사한다.
 *
 * <ul>
 *   <li>orderId: 토스 주문 번호 형식(영문 대소문자·숫자·{@code -}·{@code _}·{@code =}, 6~64자, 결정 0571의 2번).</li>
 *   <li>paymentKey: ASCII 출력 문자(0x21~0x7E) 1~200자. 공백·제어 문자·ASCII가 아닌 문자는 없다.</li>
 *   <li>amount: 양의 정수. 정수가 아닌 JSON 값은 본문을 읽을 때 400이다(결정 0072).</li>
 *   <li>문자열 항목에 숫자·불리언이 오면 문자열로 바꿔 받지 않고 400이다(결정 0541).</li>
 * </ul>
 */
public record ConfirmPaymentRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class) @NotNull @Pattern(regexp = "[A-Za-z0-9_=-]{6,64}") @Nullable String orderId,
        @JsonDeserialize(using = StrictStringDeserializer.class) @NotNull @Pattern(regexp = "[\\x21-\\x7E]{1,200}") @Nullable String paymentKey,
        @NotNull @Positive @Nullable Long amount) {
}
