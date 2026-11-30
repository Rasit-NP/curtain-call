package com.curtaincall.seatevent.application;

import java.time.Clock;

import org.springframework.stereotype.Service;

import com.curtaincall.common.api.ApiException;
import com.curtaincall.common.api.ErrorCode;
import com.curtaincall.performance.domain.Performance;
import com.curtaincall.performance.domain.PerformanceRepository;

/**
 * 좌석 알림 연결(spec 6.16)을 연다. 연결 전 오류를 명세의 순서대로 낸다: 400 INVALID_INPUT(컨트롤러의 경로 값 해석) → 404 NOT_FOUND → 409 PERFORMANCE_STARTED(R7)
 * → 503 CONNECTION_LIMIT_EXCEEDED({@link SeatEventHub}).
 *
 * <p>트랜잭션을 열지 않는다. 공연 조회는 저장소 메서드의 짧은 읽기 전용 트랜잭션으로 끝나고, 연결 등록(좌석 알림 스레드의 일)을 기다리는 동안이나 연결이 열려 있는 동안
 * DB 연결을 잡지 않는다(spec 2.4).
 */
@Service
public class SeatEventService {

    private final Clock clock;
    private final PerformanceRepository performanceRepository;
    private final SeatEventLoop loop;

    public SeatEventService(Clock clock, PerformanceRepository performanceRepository, SeatEventLoop loop) {
        this.clock = clock;
        this.performanceRepository = performanceRepository;
        this.loop = loop;
    }

    /**
     * 공연 performanceId의 좌석 알림에 sink를 연결한다.
     *
     * @return 연결이 닫혔을 때(화면이 닫힘, 서버가 닫음, 오류) 부를 일
     */
    public Runnable open(long performanceId, SeatEventSink sink) {
        Performance performance = performanceRepository.findById(performanceId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "공연을 찾을 수 없습니다."));
        if (performance.hasStartedAt(clock.instant())) {
            throw new ApiException(ErrorCode.PERFORMANCE_STARTED);
        }
        return loop.connect(performanceId, sink);
    }
}
