package com.curtaincall.seatevent.infra;

import java.util.Collection;
import java.util.List;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.curtaincall.seatevent.domain.SeatChange;
import com.curtaincall.seatevent.domain.SeatChangeNotifier;

/**
 * 좌석을 바꾼 트랜잭션 안에서 PostgreSQL {@code pg_notify('seat_changes', 내용)}을 부른다(spec 2.4, 결정 0441·0450).
 * JdbcTemplate은 JPA 트랜잭션과 같은 DB 연결을 쓰므로 NOTIFY는 그 트랜잭션에 든다. PostgreSQL은 커밋된 트랜잭션의 NOTIFY만, 커밋한 뒤에 전한다.
 *
 * <p>트랜잭션 밖에서 부르면 바로 전해져 '커밋된 변경만'이 깨지므로, 트랜잭션 안에서만 부를 수 있게 한다(MANDATORY).
 */
@Component
public class PgSeatChangeNotifier implements SeatChangeNotifier {

    private static final RowCallbackHandler IGNORE = row -> {
    };

    private final JdbcTemplate jdbcTemplate;

    public PgSeatChangeNotifier(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void seatsChanged(long performanceId, Collection<Long> seatIds) {
        if (seatIds.isEmpty()) {
            return;
        }
        String payload = SeatChangePayload.format(new SeatChange(performanceId, List.copyOf(seatIds)));
        jdbcTemplate.query("SELECT pg_notify(?, ?)", IGNORE, SeatChange.CHANNEL, payload);
    }
}
