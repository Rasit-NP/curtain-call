package com.curtaincall.checkin.application;

import java.time.Instant;
import java.util.List;

import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.Seat;

/**
 * 입장 처리의 성공 결과(spec 5 {@code CheckIn}).
 *
 * @param reservationNumber 그 예매의 예매번호
 * @param performance 그 회차(공연장·작품 포함)
 * @param seats 입장한 좌석(그 예매의 모든 좌석, row, number 오름차순)
 * @param checkedInAt 기록한 입장 시각
 */
public record CheckInResult(String reservationNumber, Performance performance, List<Seat> seats, Instant checkedInAt) {
}
