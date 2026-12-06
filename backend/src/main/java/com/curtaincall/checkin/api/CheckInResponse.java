package com.curtaincall.checkin.api;

import java.time.Instant;
import java.util.List;

import com.curtaincall.checkin.application.CheckInResult;
import com.curtaincall.performance.api.PerformanceSummaryResponse;
import com.curtaincall.performance.api.SeatRefResponse;

/**
 * spec 5 {@code CheckIn}: 입장 처리(6.18)의 성공 응답. 예매번호, 그 회차, 입장한 좌석(그 예매의 모든 좌석), 기록한 입장 시각. 매수는 seats의 수다.
 * 닉네임·선물 여부 같은 회원 정보는 담지 않는다.
 */
public record CheckInResponse(String reservationNumber, PerformanceSummaryResponse performance, List<SeatRefResponse> seats, Instant checkedInAt) {

    public static CheckInResponse from(CheckInResult result) {
        return new CheckInResponse(
                result.reservationNumber(),
                PerformanceSummaryResponse.from(result.performance()),
                result.seats().stream().map(SeatRefResponse::from).toList(),
                result.checkedInAt());
    }
}
