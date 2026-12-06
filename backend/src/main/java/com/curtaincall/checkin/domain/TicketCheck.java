package com.curtaincall.checkin.domain;

import org.jspecify.annotations.Nullable;

import com.curtaincall.reservation.domain.Reservation;

/**
 * 입장 처리의 표 조건 판정(R15, spec 2.7의 5~8번, 6.18의 7~10번, 결정 0703의 1번). 예매 행을 잠근 뒤 읽은 값으로 처음 걸린 조건 하나를 돌려준다.
 * 순서: 예전 QR 코드 → 취소한 예매 → 다른 회차의 표 → 이미 입장 → 입장할 수 있음.
 *
 * <ul>
 *   <li>예전 QR 코드: 입장 코드로 찾았는데 잠근 뒤 그 예매의 입장 코드가 찍은 값과 다르다(찾은 뒤 선물이 바꿈). 예매번호로 찾았으면 보지 않는다(예매번호는 바뀌지 않는다).
 *       잠그기 전에 지난 입장 코드로 찾은 값은 호출하는 쪽이 이미 거절한다.</li>
 *   <li>취소가 다른 회차보다 먼저다(취소한 표는 어느 회차에서도 들어갈 수 없다). 다른 회차가 이미 입장보다 먼저다(다른 회차의 입장 여부는 이 회차와 관계없다).</li>
 * </ul>
 * 회차의 조건(없음·맡지 않음, 입장 가능 시간)은 표를 찾기 전에 호출하는 쪽이 본다.
 */
public final class TicketCheck {

    private TicketCheck() {
    }

    /** 판정 결과. */
    public enum Verdict {
        /** 입장할 수 있다. */
        ADMIT,
        /** 409 TICKET_REPLACED. */
        REPLACED,
        /** 409 TICKET_CANCELED. */
        CANCELED,
        /** 409 WRONG_PERFORMANCE. */
        WRONG_PERFORMANCE,
        /** 409 ALREADY_CHECKED_IN. */
        ALREADY_CHECKED_IN
    }

    /**
     * @param locked 잠근 뒤 읽은 예매
     * @param scannedEntryCode 찍은 입장 코드. 예매번호로 찾았으면 null
     * @param performanceId 직원이 고른 회차
     */
    public static Verdict judge(Reservation locked, @Nullable String scannedEntryCode, long performanceId) {
        if (scannedEntryCode != null && !scannedEntryCode.equals(locked.getEntryCode())) {
            return Verdict.REPLACED;
        }
        if (locked.isCanceled()) {
            return Verdict.CANCELED;
        }
        if (locked.getPerformanceId() != performanceId) {
            return Verdict.WRONG_PERFORMANCE;
        }
        if (locked.isCheckedIn()) {
            return Verdict.ALREADY_CHECKED_IN;
        }
        return Verdict.ADMIT;
    }
}
