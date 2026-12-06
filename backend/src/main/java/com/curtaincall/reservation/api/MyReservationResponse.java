package com.curtaincall.reservation.api;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.curtaincall.performance.api.PerformanceSummaryResponse;
import com.curtaincall.performance.api.SeatRefResponse;
import com.curtaincall.reservation.application.MyReservation;

/**
 * spec 5 {@code MyReservation}: 내 예매(6.8)의 항목. {@link ReservationResponse}의 항목에 giftedBy(선물받은 예매면 보낸 사람의 닉네임, 아니면 null)와
 * splittable(이 예매의 결제가 나눠 선물할 수 있는 결제인지, 결정 0662의 1번), checkedInAt(입장 처리한 시각, 입장 전이면 null, R15)을 더한다.
 * 입장 코드는 담지 않는다(예매 상세에만, 값이 나가는 곳을 줄인다, 결정 0704의 6번).
 * 결제 응답(6.7)의 Reservation에 더하지 않는 것은 이미 저장된 멱등 응답과 모양이 달라지기 때문이다(결정 0400). null이어도 항목은 빠지지 않는다.
 */
public record MyReservationResponse(
        long id,
        PerformanceSummaryResponse performance,
        List<SeatRefResponse> seats,
        long amount,
        Instant reservedAt,
        @Nullable String giftedBy,
        boolean splittable,
        @Nullable Instant checkedInAt) {

    public static MyReservationResponse from(MyReservation mine) {
        ReservationResponse reservation = ReservationResponse.from(mine.reservation());
        return new MyReservationResponse(
                reservation.id(),
                reservation.performance(),
                reservation.seats(),
                reservation.amount(),
                reservation.reservedAt(),
                mine.giftedBy(),
                mine.splittable(),
                mine.reservation().reservation().getCheckedInAt());
    }
}
