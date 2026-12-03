package com.curtaincall.queue.api;

import com.curtaincall.queue.domain.QueuePosition;
import com.curtaincall.queue.domain.QueueState;

/** spec 5장 {@code QueueStatus { status, ahead }}. status는 WAITING이나 ADMITTED, ahead는 내 앞에 기다리는 사람 수(입장했으면 0). */
public record QueueStatusResponse(QueueState status, long ahead) {

    public static QueueStatusResponse from(QueuePosition position) {
        return new QueueStatusResponse(position.state(), position.ahead());
    }
}
