package com.curtaincall.queue.domain;

import java.util.Optional;

/**
 * 대기열 저장소(spec 2.6). 모든 동작은 먼저 그 공연의 입장 끝남 → 무응답 → 채우기를 scope의 현재 시각으로 한 뒤 그 동작을 한다.
 * 동작 하나는 한 번에 끝나 다른 동작이 끼지 않는다. 저장소가 응답하지 않으면 {@link QueueUnavailableException}을 던진다.
 * 구현은 Redis의 Lua 스크립트다({@code queue.infra.RedisQueueStore}).
 */
public interface QueueStore {

    /** 줄 서기(6.17 POST). 이미 기다리거나 입장해 있으면 그대로이고, 없으면 맨 뒤에 서며 자리가 있으면 바로 입장한다. */
    QueuePosition enter(QueueScope scope, long userId);

    /** 순서 확인(6.17 GET). 기다리면 마지막 확인 시각을 고친다. 줄에 없으면 빈 값이다. */
    Optional<QueuePosition> check(QueueScope scope, long userId);

    /** 나가기·반납(6.17 DELETE). 기다림·입장·끝난 입장 기록을 모두 지우고, 비운 자리로 다음 사람을 입장시킨다. */
    void leave(QueueScope scope, long userId);

    /** 선점의 입장 확인(R13, 6.4). 자리는 바꾸지 않는다. */
    Admission admission(QueueScope scope, long userId);

    /** 결제 승인 뒤 반납(6.7). 입장해 있을 때만 지우고 다음 사람을 입장시킨다. */
    void release(QueueScope scope, long userId);

    /** 모든 공연의 대기열을 지운다(E2E 데이터 초기화, 6.9). */
    void clear();
}
