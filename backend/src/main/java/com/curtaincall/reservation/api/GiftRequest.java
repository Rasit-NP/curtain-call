package com.curtaincall.reservation.api;

import java.util.List;
import java.util.Set;

import org.hibernate.validator.constraints.UniqueElements;
import org.jspecify.annotations.Nullable;

import com.curtaincall.common.api.StrictStringDeserializer;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.annotation.JsonDeserialize;

/**
 * spec 6.15 요청: {@code {"recipientNickname": "봄날", "seatIds": [103, 104]}}. 400 INVALID_INPUT이다:
 * <ul>
 *   <li>recipientNickname이 없거나(null 포함) 문자열이 아니거나 닉네임 규칙에 맞지 않음. 규칙은 {@link com.curtaincall.auth.domain.Nickname} 한곳에서 검사하고(회원가입과 같다),
 *       문자열이 아닌 값(숫자·불리언·배열·객체)은 본문을 읽을 때 {@link StrictStringDeserializer}가 거절한다.</li>
 *   <li>seatIds가 배열이 아니거나 비었거나 5개 이상이거나 양의 정수가 아닌 값·같은 값이 있음(결정 0664). 없거나 null이면 이 예매의 모든 좌석이다(통째 선물, 지금 화면).</li>
 * </ul>
 */
public record GiftRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class) @Nullable String recipientNickname,
        @Size(min = 1, max = 4) @UniqueElements @Nullable List<@NotNull @Positive Long> seatIds) {

    /** 선물할 좌석(집합으로 비교한다). 없으면 null. */
    @Nullable Set<Long> seatIdSet() {
        return seatIds == null ? null : Set.copyOf(seatIds);
    }
}
