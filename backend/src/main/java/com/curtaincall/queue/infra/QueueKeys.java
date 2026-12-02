package com.curtaincall.queue.infra;

import java.util.List;

/**
 * 공연 하나의 대기열 키(결정 0611의 1번). 중괄호 안의 공연 id는 Redis 클러스터에서도 한 공연의 키가 한 곳에 모이게 하는 표시다.
 * 스크립트({@code queue/queue.lua})는 이 순서대로 받는다.
 */
public record QueueKeys(String seq, String waiting, String seen, String admitted, String ended) {

    /** 모든 공연의 대기열 키에 맞는 패턴(E2E 데이터 초기화, 테스트의 정리). */
    public static final String ALL_PATTERN = "queue:*";

    public static QueueKeys of(long performanceId) {
        String prefix = "queue:{" + performanceId + "}:";
        return new QueueKeys(prefix + "seq", prefix + "waiting", prefix + "seen", prefix + "admitted", prefix + "ended");
    }

    public List<String> asList() {
        return List.of(seq, waiting, seen, admitted, ended);
    }
}
