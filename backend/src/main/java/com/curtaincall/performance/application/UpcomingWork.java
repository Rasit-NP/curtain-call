package com.curtaincall.performance.application;

import java.util.List;

import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.Work;

/**
 * 작품별 공연 목록(spec 6.12)의 한 작품. 그 작품의 시작하지 않은 회차(R7)를 시작 시각 오름차순, 같으면 id 오름차순으로 가진다. 회차는 하나 이상이다.
 * 회차는 공연장과 작품을 읽어 둔 상태다.
 */
public record UpcomingWork(Work work, List<Performance> performances) {
}
