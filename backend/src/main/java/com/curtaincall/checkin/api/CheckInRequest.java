package com.curtaincall.checkin.api;

import org.jspecify.annotations.Nullable;

import com.curtaincall.common.api.StrictStringDeserializer;
import com.curtaincall.reservation.domain.EntryCodeMask;

import tools.jackson.databind.annotation.JsonDeserialize;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * spec 6.18 입장 처리 요청: {@code {"entryCode": "CC1-…"}} 또는 {@code {"reservationNumber": "2026-1201-4839-2071"}}. 400 INVALID_INPUT이다:
 * <ul>
 *   <li>둘 다 있거나 둘 다 없음(null 포함).</li>
 *   <li>entryCode가 문자열이 아니거나 1~100자가 아님. 모양({@code CC1-…})은 검사하지 않고 그대로 찾는다(대소문자를 바꾸지 않는다, 결정 0704의 2번).</li>
 *   <li>reservationNumber가 문자열이 아니거나 예매번호 모양({@code YYYY-MMDD-NNNN-NNNN}, 숫자 16자리와 하이픈 셋)과 정확히 같지 않음.</li>
 * </ul>
 * 문자열이 아닌 값(숫자·불리언·배열·객체)은 본문을 읽을 때 {@link StrictStringDeserializer}가 거절한다(결정 0541).
 * 스프링 웹의 DEBUG·TRACE 로그가 읽은 본문을 {@code toString()}으로 남기므로 {@code toString()}은 입장 코드를 가린다({@link EntryCodeMask}).
 */
public record CheckInRequest(
        @JsonDeserialize(using = StrictStringDeserializer.class) @Size(min = 1, max = 100) @Nullable String entryCode,
        @JsonDeserialize(using = StrictStringDeserializer.class) @Pattern(regexp = "[0-9]{4}-[0-9]{4}-[0-9]{4}-[0-9]{4}") @Nullable String reservationNumber) {

    /** 입장 코드와 예매번호 중 정확히 하나만 있다. */
    @AssertTrue
    public boolean isExactlyOneTicket() {
        return (entryCode == null) != (reservationNumber == null);
    }

    @Override
    public String toString() {
        return "CheckInRequest[entryCode=" + EntryCodeMask.mask(entryCode) + ", reservationNumber=" + reservationNumber + "]";
    }
}
