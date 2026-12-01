package com.curtaincall.common.api;

import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

/**
 * 요청 본문의 문자열 항목에 JSON 문자열만 받는다(spec 6.1·6.11·6.15의 '문자열이 아님'은 400 INVALID_INPUT). 항목에 {@code @JsonDeserialize(using = ...)}로 붙인다.
 * 요청 본문의 모든 문자열 항목에 붙인다(로그인·회원가입·예매 선물, 결정 0540·0541). {@code RequestBodyStringFieldsTest}가 빠진 항목을 찾는다.
 *
 * <p>Jackson은 스칼라 바꿔 받기를 꺼도({@code allow-coercion-of-scalars: false}, 결정 0072) 숫자·불리언을 문자열 항목에 넣으면 {@code "123"}·{@code "true"}로
 * 바꿔 받는다(그 설정은 문자열을 숫자·불리언으로 바꾸는 쪽만 막는다). 그러면 예매 선물의 받는 사람 닉네임에 온 {@code 123}이 닉네임 규칙(영문·숫자 2~10자)을 통과해
 * 400이 아니라 받는 사람을 찾는 단계까지 간다(결정 0412). JSON 문자열이 아니면 본문을 읽지 못한 것으로 끝내 400 INVALID_INPUT이 된다.
 * JSON {@code null}은 이 역직렬화기를 거치지 않고 null이 된다(없는 항목과 같게 검사하는 쪽이 거절한다).
 */
public class StrictStringDeserializer extends ValueDeserializer<String> {

    @Override
    public String deserialize(JsonParser parser, DeserializationContext context) throws JacksonException {
        if (parser.currentToken() != JsonToken.VALUE_STRING) {
            return (String) context.handleUnexpectedToken(String.class, parser);
        }
        return parser.getString();
    }
}
