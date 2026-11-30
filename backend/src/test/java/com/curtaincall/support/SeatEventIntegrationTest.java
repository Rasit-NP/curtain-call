package com.curtaincall.support;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.curtaincall.seatevent.application.SeatEventLoop;

/**
 * 좌석 알림(SSE, spec 6.16) 통합 테스트의 기반. 실제 서버(Tomcat)를 빈 포트에 띄워 {@link SseClient}로 연결하고, 선점·결제 같은 요청은 MockMvc로 보낸다.
 * 두 쪽이 같은 애플리케이션 컨텍스트(같은 좌석 알림 스레드, 같은 LISTEN 연결, 같은 DB)를 쓴다.
 *
 * <ul>
 *   <li>MVC의 비동기 요청 시간 제한을 짧게(500ms) 둔다. 좌석 알림 연결은 시간 제한을 쓰지 않으므로 그보다 오래 열려 있어야 한다(spec 6.16).</li>
 *   <li>DB 연결 풀을 4개로, 좌석 알림 연결 한도를 5개로 둔다. 알림 연결이 DB 연결을 잡으면 풀보다 많은 알림 연결을 연 뒤 다른 요청이 멈춘다.</li>
 *   <li>테스트마다 시작 전에 좌석 알림 연결과 상태를 모두 지운다(테이블을 비워 공연 id가 다시 1부터다). 끝나면 연 연결을 끊는다.</li>
 *   <li>시각은 {@link MutableClock}으로 옮기고, 모아 둔 알림·만료·시작·주석 줄은 {@link SeatEventLoop#runDue()}로 돌린다.
 *       알림이 '오지 않음'은 기다려 보지 않고 뒤에 일으킨 변경의 알림이 먼저 오는지로 본다(결정 0443).</li>
 * </ul>
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.mvc.async.request-timeout=500ms",
        "spring.datasource.hikari.maximum-pool-size=4",
        "curtaincall.seat-events.max-connections=5",
})
public abstract class SeatEventIntegrationTest extends IntegrationTest {

    /** 명세 값: 한 연결에 알림은 1초에 한 번을 넘지 않는다. */
    protected static final Duration ONE_SECOND = Duration.ofSeconds(1);
    /** 명세 값: 연결한 지 15초가 지나지 않은 연결은 새 연결이다. 주석 줄도 15초마다다. */
    protected static final Duration FIFTEEN_SECONDS = Duration.ofSeconds(15);
    /** 이 컨텍스트의 좌석 알림 연결 한도(위 설정). */
    protected static final int MAX_CONNECTIONS = 5;

    @LocalServerPort
    protected int port;

    @Autowired
    protected SeatEventLoop seatEvents;

    private final List<SseClient> clients = new ArrayList<>();

    @BeforeEach
    void closeSeatEvents() {
        seatEvents.closeAll();
    }

    @AfterEach
    void closeClients() {
        clients.forEach(SseClient::close);
        clients.clear();
    }

    protected static String seatEventsPath(Object performanceId) {
        return "/api/performances/" + performanceId + "/seat-events";
    }

    /** 좌석 알림에 연결한다(응답 헤더까지). headers는 이름·값을 번갈아 준다. */
    protected SseClient connect(Object performanceId, String... headers) {
        SseClient client = SseClient.connect(port, seatEventsPath(performanceId), headers);
        clients.add(client);
        return client;
    }

    /** 좌석 알림에 연결하고 200과 ': connected'를 확인한다. */
    protected SseClient subscribe(long performanceId) {
        SseClient client = connect(performanceId);
        assertThat(client.status()).isEqualTo(200);
        assertThat(client.nextComment(SseClient.WAIT)).isEqualTo("connected");
        return client;
    }

    /**
     * 다음 seats 이벤트를 기다리되, 0.3초 안에 오지 않으면 시계를 1초 옮겨 모아 둔 알림을 보내게 한다. 앞 단계의 알림이 늦게 도착해 1초 묶음에 들었을 수 있을 때,
     * 그 뒤 시각에 기대지 않는 확인(표지 알림)에만 쓴다.
     */
    protected Map<Long, String> nextSeatsAdvancing(SseClient client) {
        long deadline = System.nanoTime() + SseClient.WAIT.toNanos();
        while (System.nanoTime() < deadline) {
            SseClient.Frame frame = client.nextFrame(Duration.ofMillis(300));
            if (frame == SseClient.END) {
                throw new AssertionError("seats 이벤트를 기다리는 동안 응답이 끝났다: " + client.received());
            }
            if (frame == null) {
                advance(ONE_SECOND);
            } else if (!frame.isComment()) {
                assertThat(frame.event()).isEqualTo("seats");
                return SseClient.seats(frame);
            }
        }
        throw new AssertionError(SseClient.WAIT + " 안에 seats 이벤트가 오지 않았다: " + client.received());
    }

    /** 시계를 옮기고 그때까지 할 일(모아 둔 알림, 만료, 시작, 주석 줄)을 돌린다. */
    protected void advance(Duration duration) {
        clock.advance(duration);
        seatEvents.runDue();
    }
}
