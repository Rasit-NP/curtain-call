package com.curtaincall.reservation.api;

import java.util.List;
import java.util.Set;

import org.hibernate.validator.constraints.UniqueElements;
import org.jspecify.annotations.Nullable;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * spec 6.13 요청 본문(없어도 된다): {@code {"seatIds": [101, 102]}}. seatIds는 확인 창이 보여 준 이 예매의 좌석이다(확인용, 고르는 항목이 아니다).
 * 없거나 null이면 지금 좌석 그대로 취소한다(본문 없는 지금 화면의 요청과 같다). 있으면 1~4개의 서로 다른 양의 정수여야 하고, 아니면 400 INVALID_INPUT이다(결정 0664).
 */
public record CancelReservationRequest(@Size(min = 1, max = 4) @UniqueElements @Nullable List<@NotNull @Positive Long> seatIds) {

    /** 확인 창의 좌석(집합으로 비교한다). 없으면 null. */
    @Nullable Set<Long> seatIdSet() {
        return seatIds == null ? null : Set.copyOf(seatIds);
    }
}
