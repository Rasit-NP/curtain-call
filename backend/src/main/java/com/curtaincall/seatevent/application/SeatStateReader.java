package com.curtaincall.seatevent.application;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * 좌석 알림이 DB에서 좌석의 API 상태를 읽는 곳(spec 2.4, 결정 0441). 알림을 보낼 때마다 다시 읽으므로 보내는 값은 늘 그 순간의 커밋된 상태다.
 * 잠그지 않고 읽고, 읽은 뒤 DB 연결을 바로 돌려준다(좌석 알림 연결은 DB 연결을 잡지 않는다).
 */
public interface SeatStateReader {

    /** 공연의 시작 시각과 모든 좌석의 now 기준 API 상태. 공연이 없으면 비어 있다. */
    Optional<Snapshot> load(long performanceId, Instant now);

    /** 공연 performanceId의 좌석 중 seatIds의 now 기준 API 상태(순서 없음). 그 공연의 좌석이 아닌 id는 빠진다. */
    List<SeatState> read(long performanceId, Collection<Long> seatIds, Instant now);

    /** 처음 연결할 때 읽는 공연의 상태. */
    record Snapshot(Instant startsAt, List<SeatState> seats) {
    }
}
