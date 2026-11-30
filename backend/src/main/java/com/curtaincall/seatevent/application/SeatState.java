package com.curtaincall.seatevent.application;

import java.time.Instant;
import java.util.Comparator;

import org.jspecify.annotations.Nullable;

import com.curtaincall.performance.domain.SeatOrder;
import com.curtaincall.performance.domain.SeatStatus;

/**
 * 좌석 하나의 어느 시각의 API 상태(spec 2.2, 6.3과 같은 판정). 좌석 알림이 보내고 비교하는 값이다.
 *
 * @param row 표시 이름의 줄(좌석 순서를 정할 때만 쓴다)
 * @param number 표시 이름의 번호(좌석 순서를 정할 때만 쓴다)
 * @param status API 상태
 * @param expiresAt status가 HELD일 때 그 좌석을 잡은 선점의 만료 시각. 이 시각에 좌석을 다시 판정해 알린다(R3). HELD가 아니면 null
 */
public record SeatState(long id, String row, int number, SeatStatus status, @Nullable Instant expiresAt) {

    /** 좌석 순서(spec 5): row(코드 포인트 순서), number 오름차순. */
    public static final Comparator<SeatState> SEAT_ORDER = SeatOrder.byRowAndNumber(SeatState::row, SeatState::number);
}
