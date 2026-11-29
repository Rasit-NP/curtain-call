package com.curtaincall.reservation.domain;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.function.IntSupplier;
import java.util.function.Predicate;

/**
 * 예매번호(spec 2.1 '예매번호', 결정 0360). 형식은 {@code YYYY-MMDD-NNNN-NNNN}이다. 앞 8자리는 예매 시각(reservedAt)의 한국 날짜, 뒤 8자리는 무작위 숫자다.
 * 모든 예매(취소한 예매 포함)에서 고유하다. DB 유니크 제약({@code uk_reservations_reservation_number})이 마지막으로 막는다.
 *
 * <p>만드는 방법(결정 0371): 무작위 숫자를 뽑아 이미 쓰인 번호면 다시 뽑는다. 같은 한국 날짜의 예매끼리만 겹칠 수 있고 하루 1억 개라 거의 겹치지 않지만,
 * 겹치면 예매를 만들지 못하므로 확인한다. {@value #MAX_DRAWS}번을 뽑아도 모두 쓰였으면 예외다(번호 없이 예매를 만들지 않는다).
 */
public final class ReservationNumber {

    /** 한국 날짜(spec 2.1). 예매번호는 한국 시간으로 예매한 날을 보여 준다. */
    public static final ZoneId KOREA = ZoneId.of("Asia/Seoul");
    /** 뒤 8자리 무작위 숫자의 개수: 0 ~ 99,999,999. */
    public static final int RANDOM_BOUND = 100_000_000;
    static final int MAX_DRAWS = 10;

    private ReservationNumber() {
    }

    /**
     * 예매 시각과 무작위 숫자로 예매번호를 만든다. 예: 2026-12-01T10:03:00Z(한국 12월 1일)와 48392071 → {@code 2026-1201-4839-2071}.
     *
     * @param randomDigits 0 이상 {@link #RANDOM_BOUND} 미만. 0으로 채워 8자리로 쓴다
     */
    public static String format(Instant reservedAt, int randomDigits) {
        if (randomDigits < 0 || randomDigits >= RANDOM_BOUND) {
            throw new IllegalArgumentException("무작위 숫자는 8자리 이하의 0 이상 정수여야 한다: " + randomDigits);
        }
        LocalDate date = LocalDate.ofInstant(reservedAt, KOREA);
        String digits = String.format("%08d", randomDigits);
        return String.format("%04d-%02d%02d-%s-%s",
                date.getYear(), date.getMonthValue(), date.getDayOfMonth(), digits.substring(0, 4), digits.substring(4));
    }

    /**
     * 쓰이지 않은 예매번호를 만든다. randomDigits로 뽑은 번호가 taken이면 다시 뽑고, {@value #MAX_DRAWS}번을 뽑아도 모두 쓰였으면 예외다.
     *
     * @param randomDigits 0 이상 {@link #RANDOM_BOUND} 미만의 무작위 숫자를 뽑는다
     * @param taken 이미 쓰인 번호인지(DB에 같은 예매번호가 있는지)
     * @throws IllegalStateException 쓰이지 않은 번호를 찾지 못했으면
     */
    public static String issue(Instant reservedAt, IntSupplier randomDigits, Predicate<String> taken) {
        for (int draw = 0; draw < MAX_DRAWS; draw++) {
            String candidate = format(reservedAt, randomDigits.getAsInt());
            if (!taken.test(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException(MAX_DRAWS + "번을 뽑아도 쓰이지 않은 예매번호를 찾지 못했다");
    }
}
