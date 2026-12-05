package com.curtaincall.reservation.api;

import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.auth.api.CurrentUserId;
import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.reservation.application.ReservationCancelService;
import com.curtaincall.reservation.application.ReservationGiftService;
import com.curtaincall.reservation.application.ReservationQueryService;

import jakarta.validation.Valid;

/** 내 예매(spec 6.8), 내 예매 상세(6.14), 예매 취소(6.13, R9), 예매 선물(6.15, R10). 로그인이 필요한 경로다(보안 설정은 SecurityConfig, R6). */
@RestController
@RequestMapping("/api/reservations")
public class ReservationController {

    private final ReservationQueryService reservationQueryService;
    private final ReservationCancelService reservationCancelService;
    private final ReservationGiftService reservationGiftService;

    public ReservationController(ReservationQueryService reservationQueryService, ReservationCancelService reservationCancelService,
            ReservationGiftService reservationGiftService) {
        this.reservationQueryService = reservationQueryService;
        this.reservationCancelService = reservationCancelService;
        this.reservationGiftService = reservationGiftService;
    }

    /**
     * spec 6.8 내 예매. 오류: 401 AUTH_REQUIRED(보안 설정). 취소한 예매와 선물한 예매는 빠지고, 선물받은 예매는 giftedBy와 함께 나온다. 없으면 {@code []}.
     */
    @GetMapping
    public List<MyReservationResponse> findMine(@CurrentUserId long userId) {
        return reservationQueryService.findMine(userId).stream().map(MyReservationResponse::from).toList();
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
     * spec 6.13 예매 취소. 요청 본문은 없어도 되고({@link CancelReservationRequest}), Idempotency-Key는 없다. 성공과 이미 취소한 예매(좌석 목록이 같거나 없음)는 204다.
     * 오류 순서: 401 AUTH_REQUIRED(보안 설정) → 400 INVALID_INPUT(reservationId가 정수가 아님, 본문이 JSON이 아님, seatIds 형식) → 404 NOT_FOUND
     * → 409 PERFORMANCE_STARTED → 409 RESERVATION_CHANGED → 409 CANCEL_DEADLINE_PASSED → 402 REFUND_FAILED → 502 PAYMENT_GATEWAY_ERROR(서비스).
     * 402는 서비스가 토스의 거절 횟수만 커밋한 뒤 결과로 알려 주고(결정 0582), 여기서 응답한다.
     */
    @PostMapping("/{reservationId}/cancel")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@CurrentUserId long userId, @PathVariable long reservationId,
            @Valid @RequestBody(required = false) @Nullable CancelReservationRequest request) {
        Set<Long> seatIds = request == null ? null : request.seatIdSet();
        switch (reservationCancelService.cancel(userId, reservationId, seatIds)) {
            case CANCELED -> {
                // 204
            }
            case REFUND_DECLINED -> throw new ApiException(ErrorCode.REFUND_FAILED);
        }
    }

    /**
     * spec 6.15 예매 선물. Idempotency-Key는 없다. 성공과 이미 이 받는 사람에게 선물한 예매는 204다. 오류 순서: 401 AUTH_REQUIRED(보안 설정)
     * → 400 INVALID_INPUT(reservationId가 정수가 아님, 본문이 JSON이 아니거나 읽을 수 없음, seatIds 형식, 닉네임 규칙) → 404 NOT_FOUND → 409 PERFORMANCE_STARTED
     * → 409 REGIFT_NOT_ALLOWED → 409 RESERVATION_CHANGED → 409 SPLIT_GIFT_NOT_ALLOWED → 404 RECIPIENT_NOT_FOUND → 400 GIFT_TO_SELF
     * → 409 HOLD_LIMIT_EXCEEDED(서비스). seatIds 형식(Bean Validation)은 닉네임 규칙(서비스)보다 먼저 보지만 둘 다 400 INVALID_INPUT이다.
     */
    @PostMapping(path = "/{reservationId}/gift", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void gift(@CurrentUserId long userId, @PathVariable long reservationId, @Valid @RequestBody GiftRequest request) {
        reservationGiftService.gift(userId, reservationId, request.recipientNickname(), request.seatIdSet());
    }
}
