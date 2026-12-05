package com.curtaincall.reservation.application;

import org.jspecify.annotations.Nullable;

/**
 * 내 예매(spec 6.8)의 항목에 필요한 값(spec 5 {@code MyReservation}).
 *
 * @param reservation 예매와 공연(공연장·작품 포함), 좌석(row, number 오름차순). 결제 응답과 같은 값이다
 * @param giftedBy 선물받은 예매(R10)면 보낸 사람의 지금 닉네임(저장한 대로), 아니면 null
 * @param splittable 이 예매의 결제가 나눠 선물할 수 있는 결제인지(결정 0662의 1번). 선물받은 예매에도 결제의 값을 그대로 담는다
 */
public record MyReservation(ReservationDetail reservation, @Nullable String giftedBy, boolean splittable) {
}
