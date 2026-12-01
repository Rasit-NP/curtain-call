package com.curtaincall.performance.domain;

import org.jspecify.annotations.Nullable;

/**
 * 한 공연의 좌석을 (저장 상태, 좌석을 잡은 선점)으로 묶은 좌석 수. 작품별 공연 목록의 남은 좌석 수(spec 6.12)를 셀 때 좌석 엔티티를 모두 읽지 않으려고 쓴다.
 * HELD 좌석은 선점(holdId)마다 따로 묶이므로, 묶음마다 좌석의 API 상태(spec 2.2)를 한 번 판정하면 된다. HELD가 아닌 좌석은 holdId가 없다.
 */
public record SeatGroupCount(long performanceId, SeatStatus status, @Nullable Long holdId, long count) {
}
