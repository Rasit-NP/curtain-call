package com.curtaincall.queue.domain;

/**
 * 대기열에서 내 자리(spec 2.6, 6.17). ahead는 내 앞에 기다리는 사람 수이고, 입장했으면 0이다. 입장한 사람은 ahead에 들지 않는다.
 * 입장 인원·순번·입장 만료 시각은 담지 않는다(결정 0610의 2·8번).
 */
public record QueuePosition(QueueState state, long ahead) {

    public QueuePosition {
        if (ahead < 0 || (state == QueueState.ADMITTED && ahead != 0)) {
            throw new IllegalArgumentException("내 앞 사람 수가 맞지 않는다: " + state + " " + ahead);
        }
    }

    public static QueuePosition admitted() {
        return new QueuePosition(QueueState.ADMITTED, 0);
    }

    public static QueuePosition waiting(long ahead) {
        return new QueuePosition(QueueState.WAITING, ahead);
    }
}
