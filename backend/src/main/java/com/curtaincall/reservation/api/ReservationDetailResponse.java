package com.curtaincall.reservation.api;

import java.time.Instant;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.curtaincall.performance.api.PerformanceSummaryResponse;
import com.curtaincall.performance.api.SeatPlaceResponse;
import com.curtaincall.performance.api.SeatRefResponse;
import com.curtaincall.reservation.application.ReservationTicket;
import com.curtaincall.reservation.domain.Cancellation;
import com.curtaincall.reservation.domain.EntryCodeMask;

/**
 * spec 5 {@code ReservationDetail}. id·performance·seats·amount·reservedAt은 {@link ReservationResponse}와 같고, 예매번호, 취소 가능 여부(R9),
 * 그 공연의 모든 좌석 위치, 선물받은 예매(R10)면 보낸 사람의 닉네임(giftedBy, 아니면 null이고 항목은 빠지지 않는다),
 * 이 예매의 결제가 나눠 선물할 수 있는 결제인지(splittable, 결정 0662의 1번), 입장 코드(entryCode, R14, 화면이 QR 코드로 그린다, 입장한 뒤에도 담는다),
 * 입장 처리한 시각(checkedInAt, R15, 입장 전이면 null)을 더한다.
 * 예매번호는 이 응답에만 둔다(결제 응답의 Reservation에 더하면 이미 저장된 멱등 응답과 모양이 달라진다).
 * 스프링 웹의 TRACE 로그가 쓴 응답을 {@code toString()}으로 남기므로 {@code toString()}은 입장 코드를 가린다({@link EntryCodeMask}).
 */
public record ReservationDetailResponse(
        long id,
        String reservationNumber,
        PerformanceSummaryResponse performance,
        List<SeatRefResponse> seats,
        long amount,
        Instant reservedAt,
        Cancellation cancellation,
        List<SeatPlaceResponse> seatMap,
        @Nullable String giftedBy,
        boolean splittable,
        String entryCode,
        @Nullable Instant checkedInAt) {

    public static ReservationDetailResponse from(ReservationTicket ticket) {
        ReservationResponse reservation = ReservationResponse.from(ticket.reservation());
        return new ReservationDetailResponse(
                reservation.id(),
                ticket.reservation().reservation().getReservationNumber(),
                reservation.performance(),
                reservation.seats(),
                reservation.amount(),
                reservation.reservedAt(),
                ticket.cancellation(),
                ticket.seatMap().stream().map(SeatPlaceResponse::from).toList(),
                ticket.giftedBy(),
                ticket.splittable(),
                ticket.reservation().reservation().getEntryCode(),
                ticket.reservation().reservation().getCheckedInAt());
    }

    @Override
    public String toString() {
        return "ReservationDetailResponse[id=" + id + ", reservationNumber=" + reservationNumber + ", performance=" + performance + ", seats=" + seats
                + ", amount=" + amount + ", reservedAt=" + reservedAt + ", cancellation=" + cancellation + ", seatMap=" + seatMap + ", giftedBy=" + giftedBy
                + ", splittable=" + splittable + ", entryCode=" + EntryCodeMask.mask(entryCode) + ", checkedInAt=" + checkedInAt + "]";
    }
}
