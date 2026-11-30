package com.curtaincall.performance.domain;

import java.util.Arrays;
import java.util.Comparator;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/**
 * 좌석 목록의 순서(spec 5): row, number 오름차순. row는 문자열 코드 포인트 순서, number는 숫자 순서다(A2가 A10보다 앞).
 *
 * <p>공연 상세는 DB가 정렬한다(seat_row COLLATE "C": UTF-8 바이트 순서 = 코드 포인트 순서, V2 마이그레이션). 이미 읽은 좌석을
 * 자바에서 정렬할 때(선점 응답) 같은 순서가 되도록 이것을 쓴다. {@link String#compareTo}는 UTF-16 단위로 비교해 보충 문자에서
 * 코드 포인트 순서와 달라진다.
 */
public final class SeatOrder {

    public static final Comparator<Seat> BY_ROW_AND_NUMBER = byRowAndNumber(Seat::getRow, Seat::getNumber);

    private SeatOrder() {
    }

    /** 좌석이 아닌 값(좌석 알림의 좌석 상태 등)을 같은 좌석 순서로 정렬한다. row와 number를 꺼내는 함수를 받는다. */
    public static <T> Comparator<T> byRowAndNumber(Function<T, String> row, ToIntFunction<T> number) {
        return Comparator.comparing(row, SeatOrder::compareRows).thenComparingInt(number);
    }

    static int compareRows(String a, String b) {
        return Arrays.compare(a.codePoints().toArray(), b.codePoints().toArray());
    }
}
