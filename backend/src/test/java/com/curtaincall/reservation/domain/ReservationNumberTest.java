package com.curtaincall.reservation.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.function.IntSupplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 예매번호(spec 2.1): {@code YYYY-MMDD-NNNN-NNNN}. 앞 8자리는 예매 시각(reservedAt)의 한국 날짜, 뒤 8자리는 무작위 숫자다.
 * 모든 예매에서 고유해야 하므로 이미 쓰인 번호가 나오면 다시 뽑는다. 스프링 컨텍스트 없이 무작위 값과 '이미 쓰임' 판정을 넘겨 확인한다.
 */
class ReservationNumberTest {

    @Test
    @DisplayName("예매번호는 YYYY-MMDD-NNNN-NNNN이고 앞 8자리는 reservedAt의 한국 날짜다(한국 날짜가 바뀌는 15:00Z 1초 전과 그 시각)")
    void formatUsesKoreanDateOfReservedAt() {
        assertThat(ReservationNumber.format(Instant.parse("2026-12-01T14:59:59Z"), 48392071)).isEqualTo("2026-1201-4839-2071");
        assertThat(ReservationNumber.format(Instant.parse("2026-12-01T15:00:00Z"), 48392071)).isEqualTo("2026-1202-4839-2071");
        // 한국 시간으로 해가 바뀐다.
        assertThat(ReservationNumber.format(Instant.parse("2026-12-31T15:00:00Z"), 48392071)).isEqualTo("2027-0101-4839-2071");
    }

    @Test
    @DisplayName("뒤 8자리는 0으로 채운 8자리 숫자다(0과 99999999 포함). 그 밖의 값은 받지 않는다")
    void randomPartIsEightDigits() {
        Instant reservedAt = Instant.parse("2026-12-01T10:03:00Z");

        assertThat(ReservationNumber.format(reservedAt, 0)).isEqualTo("2026-1201-0000-0000");
        assertThat(ReservationNumber.format(reservedAt, 7)).isEqualTo("2026-1201-0000-0007");
        assertThat(ReservationNumber.format(reservedAt, 12345)).isEqualTo("2026-1201-0001-2345");
        assertThat(ReservationNumber.format(reservedAt, 99_999_999)).isEqualTo("2026-1201-9999-9999");
        assertThatThrownBy(() -> ReservationNumber.format(reservedAt, 100_000_000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReservationNumber.format(reservedAt, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("뽑은 번호가 이미 쓰였으면 다시 뽑아 쓰이지 않은 번호를 돌려준다")
    void drawsAgainWhenTaken() {
        Instant reservedAt = Instant.parse("2026-12-01T10:03:00Z");
        Deque<Integer> draws = new ArrayDeque<>(List.of(11112222, 11112222, 33334444));
        List<String> asked = new ArrayList<>();
        Set<String> taken = Set.of("2026-1201-1111-2222");

        String number = ReservationNumber.issue(reservedAt, draws::removeFirst, candidate -> {
            asked.add(candidate);
            return taken.contains(candidate);
        });

        assertThat(number).isEqualTo("2026-1201-3333-4444");
        assertThat(asked).containsExactly("2026-1201-1111-2222", "2026-1201-1111-2222", "2026-1201-3333-4444");
        assertThat(draws).isEmpty();
    }

    @Test
    @DisplayName("처음 뽑은 번호가 쓰이지 않았으면 한 번만 뽑는다")
    void drawsOnceWhenFree() {
        int[] calls = {0};
        IntSupplier draw = () -> {
            calls[0]++;
            return 55556666;
        };

        assertThat(ReservationNumber.issue(Instant.parse("2026-12-01T10:03:00Z"), draw, candidate -> false))
                .isEqualTo("2026-1201-5555-6666");
        assertThat(calls[0]).isEqualTo(1);
    }

    @Test
    @DisplayName("정한 횟수(10번)를 뽑아도 모두 쓰였으면 예외다(번호 없이 예매를 만들지 않는다)")
    void givesUpAfterMaxDraws() {
        int[] calls = {0};
        IntSupplier draw = () -> calls[0]++;

        assertThatThrownBy(() -> ReservationNumber.issue(Instant.parse("2026-12-01T10:03:00Z"), draw, candidate -> true))
                .isInstanceOf(IllegalStateException.class);
        assertThat(calls[0]).isEqualTo(10);
    }
}
