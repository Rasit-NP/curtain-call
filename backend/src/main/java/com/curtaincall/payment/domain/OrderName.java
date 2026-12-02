package com.curtaincall.payment.domain;

/**
 * 토스 결제창에 보이는 주문 이름(spec 6.7, 결정 0571의 3번): {@code {작품 제목} {좌석 수}석}. 토스는 100자까지 받으므로 넘으면 제목을 잘라 맞춘다.
 * 글자 수는 문자(코드 포인트)로 센다. 제목을 자를 때 한 글자를 반으로 나누지 않는다.
 */
public final class OrderName {

    /** 토스 결제창 SDK {@code orderName}의 최대 길이. */
    public static final int MAX_LENGTH = 100;

    private OrderName() {
    }

    public static String of(String title, int seatCount) {
        String suffix = " " + seatCount + "석";
        int room = MAX_LENGTH - suffix.codePointCount(0, suffix.length());
        String cut = title.codePointCount(0, title.length()) <= room ? title : title.substring(0, title.offsetByCodePoints(0, room));
        return cut + suffix;
    }
}
