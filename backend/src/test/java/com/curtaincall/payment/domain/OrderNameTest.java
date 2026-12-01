package com.curtaincall.payment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 토스 결제창의 주문 이름(spec 6.7, 결정 0571의 3번): '{작품 제목} {좌석 수}석', 100자를 넘으면 제목을 잘라 맞춘다. 스프링 컨텍스트 없이 만든다. */
class OrderNameTest {

    @Test
    @DisplayName("'{작품 제목} {좌석 수}석'이다")
    void titleAndSeatCount() {
        assertThat(OrderName.of("작은 방의 햄릿", 2)).isEqualTo("작은 방의 햄릿 2석");
        assertThat(OrderName.of("다락방의 갈매기", 4)).isEqualTo("다락방의 갈매기 4석");
    }

    @Test
    @DisplayName("100자는 그대로 두고, 넘으면 제목을 잘라 100자에 맞춘다(' 1석' 3자를 남긴다)")
    void cutAtHundredCharacters() {
        String exact = "가".repeat(97);
        String over = "가".repeat(98);

        assertThat(OrderName.of(exact, 1)).isEqualTo(exact + " 1석").hasSize(100);
        assertThat(OrderName.of(over, 1)).isEqualTo(exact + " 1석").hasSize(100);
    }

    @Test
    @DisplayName("글자 수는 문자(코드 포인트)로 세고, 자를 때 한 글자를 반으로 나누지 않는다")
    void countsCodePoints() {
        String emoji = "🎭";
        String title = emoji.repeat(120);

        String name = OrderName.of(title, 3);

        assertThat(name.codePointCount(0, name.length())).isEqualTo(100);
        assertThat(name).isEqualTo(emoji.repeat(97) + " 3석");
    }
}
