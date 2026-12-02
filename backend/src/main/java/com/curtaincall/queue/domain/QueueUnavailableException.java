package com.curtaincall.queue.domain;

/** 대기열 저장소(Redis)가 응답하지 않음: 연결하지 못했거나, 1초 안에 답이 없거나, 쓰기를 거절함(spec 2.6). 서비스가 503 QUEUE_UNAVAILABLE로 바꾼다. */
public class QueueUnavailableException extends RuntimeException {

    public QueueUnavailableException(Throwable cause) {
        super("대기열 저장소가 응답하지 않는다", cause);
    }
}
