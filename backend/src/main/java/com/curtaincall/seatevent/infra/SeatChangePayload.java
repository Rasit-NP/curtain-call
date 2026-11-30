package com.curtaincall.seatevent.infra;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.curtaincall.seatevent.domain.SeatChange;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * NOTIFY 내용(채널 {@code seat_changes})의 글자: {@code {"performanceId":1,"seatIds":[101,104]}}(spec 2.4, 결정 0441).
 * 보내는 쪽({@link PgSeatChangeNotifier})과 받는 쪽({@link SeatChangeListener})이 이것 하나로 맞춘다.
 */
final class SeatChangePayload {

    private static final Logger log = LoggerFactory.getLogger(SeatChangePayload.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private SeatChangePayload() {
    }

    /** 좌석 id는 오름차순으로 쓴다. */
    static String format(SeatChange change) {
        String seatIds = change.seatIds().stream().sorted().map(String::valueOf).collect(Collectors.joining(",", "[", "]"));
        return "{\"performanceId\":" + change.performanceId() + ",\"seatIds\":" + seatIds + "}";
    }

    /** 받은 글자를 읽는다. 모양이 다르면(이 앱이 보낸 것이 아님) 버리고 경고를 남긴다. */
    static Optional<SeatChange> parse(String payload) {
        try {
            Message message = JSON.readValue(payload, Message.class);
            if (message.performanceId() == null || message.seatIds() == null || message.seatIds().contains(null)) {
                throw new IllegalArgumentException("performanceId·seatIds가 없다");
            }
            return Optional.of(new SeatChange(message.performanceId(), message.seatIds()));
        } catch (JacksonException | IllegalArgumentException ex) {
            log.warn("좌석 변경 알림의 내용을 읽지 못해 버린다: {}", payload, ex);
            return Optional.empty();
        }
    }

    private record Message(Long performanceId, List<Long> seatIds) {
    }
}
