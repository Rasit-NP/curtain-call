package com.curtaincall.checkin.api;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.curtaincall.auth.api.CurrentUserId;
import com.curtaincall.checkin.application.CheckInService;
import com.curtaincall.performance.api.PerformanceSummaryResponse;

import jakarta.validation.Valid;

/**
 * 직원의 입장 처리 API(spec 6.18, R15). 둘 다 로그인이 필요하고 직원만 쓴다: 401 AUTH_REQUIRED와 403 FORBIDDEN은 보안 설정이 컨트롤러 전에 본다(StaffAuthorization).
 */
@RestController
@RequestMapping("/api/staff/performances")
public class StaffController {

    private final CheckInService checkInService;

    public StaffController(CheckInService checkInService) {
        this.checkInService = checkInService;
    }

    /** 입장 처리할 회차(spec 6.18): 맡은 공연장의 지금 입장 가능한 회차, startsAt 오름차순(같으면 id 오름차순). 없으면 {@code []}. */
    @GetMapping
    public List<PerformanceSummaryResponse> performances(@CurrentUserId long staffUserId) {
        return checkInService.performancesToday(staffUserId).stream().map(PerformanceSummaryResponse::from).toList();
    }

    /**
     * 입장 처리(spec 6.18). 오류 순서: 401 AUTH_REQUIRED → 403 FORBIDDEN(보안 설정) → 400 INVALID_INPUT(performanceId가 정수가 아님, 본문이 JSON이 아님,
     * 입장 코드·예매번호가 둘 다 있거나 둘 다 없음, 형식, 결정 0090·0091의 바인더) → 404 NOT_FOUND → 409 CHECK_IN_CLOSED → 404 TICKET_NOT_FOUND
     * → 409 TICKET_REPLACED → 409 TICKET_CANCELED → 409 WRONG_PERFORMANCE → 409 ALREADY_CHECKED_IN(서비스). 성공은 200 CheckIn이다.
     */
    @PostMapping(path = "/{performanceId}/check-ins", consumes = MediaType.APPLICATION_JSON_VALUE)
    public CheckInResponse checkIn(@CurrentUserId long staffUserId, @PathVariable long performanceId, @Valid @RequestBody CheckInRequest request) {
        return CheckInResponse.from(checkInService.checkIn(staffUserId, performanceId, request.entryCode(), request.reservationNumber()));
    }
}
