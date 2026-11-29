package com.curtaincall.reservation.api;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.auth.api.CurrentUserId;
import com.curtaincall.reservation.application.ReservationCancelService;
import com.curtaincall.reservation.application.ReservationQueryService;

/** 내 예매(spec 6.8), 내 예매 상세(6.14), 예매 취소(6.13, R9). 로그인이 필요한 경로다(보안 설정은 SecurityConfig, R6). */
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationQueryService reservationQueryService;
    private final ReservationCancelService reservationCancelService;

    public ReservationController(ReservationQueryService reservationQueryService, ReservationCancelService reservationCancelService) {
        this.reservationQueryService = reservationQueryService;
        this.reservationCancelService = reservationCancelService;
    }

    /** spec 6.8 내 예매. 오류: 401 AUTH_REQUIRED(보안 설정). 취소한 예매는 빠진다. 없으면 {@code []}. */
    @GetMapping
    public List<ReservationResponse> findMine(@CurrentUserId long userId) {
        return reservationQueryService.findMine(userId).stream().map(ReservationResponse::from).toList();
    }

    /**
     * spec 6.14 내 예매 상세. 오류 순서: 401 AUTH_REQUIRED(보안 설정) → 400 INVALID_INPUT(reservationId가 정수가 아님, 결정 0090·0091의 바인더)
     * → 404 NOT_FOUND(서비스). 공연이 시작했어도 200이다(R7).
     */
    @GetMapping("/{reservationId}")
    public ReservationDetailResponse get(@CurrentUserId long userId, @PathVariable long reservationId) {
        return ReservationDetailResponse.from(reservationQueryService.getDetail(userId, reservationId));
    }

    /**
     * spec 6.13 예매 취소. 요청 본문과 Idempotency-Key는 없다. 성공과 이미 취소한 예매는 204다. 오류 순서: 401 AUTH_REQUIRED(보안 설정)
     * → 400 INVALID_INPUT(reservationId가 정수가 아님) → 404 NOT_FOUND → 409 PERFORMANCE_STARTED → 409 CANCEL_DEADLINE_PASSED
     * → 402 REFUND_FAILED(서비스).
     */
    @PostMapping("/{reservationId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@CurrentUserId long userId, @PathVariable long reservationId) {
        reservationCancelService.cancel(userId, reservationId);
    }
}
