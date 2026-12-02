package com.curtaincall.queue.domain;

/** 대기열 자리의 상태(spec 2.6, 5장 {@code QueueStatus.status}). 줄에 없는 자리는 상태가 아니라 없음이다. */
public enum QueueState {
    /** 줄에 서 있다. 순번이 작을수록 앞이다. */
    WAITING,
    /** 그 공연의 좌석을 선점할 수 있다(R13). */
    ADMITTED
}
