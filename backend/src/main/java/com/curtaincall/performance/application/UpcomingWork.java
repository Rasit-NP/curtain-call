package com.curtaincall.performance.application;

import java.util.List;

import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.Work;

/**
 * 작품별 공연 목록(spec 6.12)의 한 작품. 그 작품의 시작하지 않은 회차(R7)를 시작 시각 오름차순, 같으면 id 오름차순으로 가진다. 회차는 하나 이상이다.
 * 회차는 공연장과 작품을 읽어 둔 상태다.
 */
public record UpcomingWork(Work work, List<UpcomingPerformance> performances) {

    /**
     * 작품의 회차 하나와 그 좌석 수(Issue #126).
     *
     * @param remainingSeats 조회 시각에 API 상태(spec 2.2)가 AVAILABLE인 좌석 수. 만료된 선점(R3)의 좌석은 들고, 유효한 선점과 판매된 좌석은 빠진다.
     * @param totalSeats 좌석 상태와 관계없이 그 회차의 좌석 수
     */
    public record UpcomingPerformance(Performance performance, long remainingSeats, long totalSeats) {
    }
}
