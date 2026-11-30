package com.curtaincall.seatevent.api;

import java.nio.charset.StandardCharsets;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.curtaincall.seatevent.application.SeatEventService;

/**
 * 좌석 알림 {@code GET /api/performances/{performanceId}/seat-events}(spec 6.16, R11). 공개 경로 {@code GET /api/performances/**}에 든다(R6, SecurityConfig).
 *
 * <ul>
 *   <li>성공하면 200 {@code text/event-stream;charset=UTF-8}으로 연결을 열어 둔다. 비동기 요청의 시간 제한을 두지 않는다(0): 서버 기본값(Tomcat 30초)이나
 *       MVC 설정의 시간 제한으로 끊기지 않는다.</li>
 *   <li>연결 전 오류(400 → 404 → 409 → 503)는 연결을 열기 전에 끝내므로 공통 처리기의 ProblemDetail로 응답한다. 매핑에 produces를 두지 않아
 *       {@code Accept: text/event-stream}으로 와도 406으로 바뀌지 않고, ProblemDetail은 application/problem+json으로 쓰인다.</li>
 *   <li>연결이 끝나면(화면이 닫힘, 서버가 닫음, 오류) 좌석 알림 스레드에서 그 연결을 뺀다.</li>
 * </ul>
 */
@RestController
public class SeatEventController {

    /** 비동기 요청의 시간 제한 없음(서블릿 AsyncContext의 0 이하). */
    static final long NO_TIMEOUT = 0L;

    private static final MediaType EVENT_STREAM_UTF8 = new MediaType(MediaType.TEXT_EVENT_STREAM, StandardCharsets.UTF_8);

    private final SeatEventService seatEventService;

    public SeatEventController(SeatEventService seatEventService) {
        this.seatEventService = seatEventService;
    }

    /** 경로 값은 다른 경로처럼 ASCII 10진 정수 표기만 long으로 해석한다(StrictLongBinding). */
    @GetMapping("/api/performances/{performanceId}/seat-events")
    public ResponseEntity<SseEmitter> seatEvents(@PathVariable long performanceId) {
        SseEmitter emitter = new SseEmitter(NO_TIMEOUT);
        Runnable onClose = seatEventService.open(performanceId, new EmitterSink(emitter));
        emitter.onCompletion(onClose);
        emitter.onTimeout(onClose);
        emitter.onError(error -> onClose.run());
        return ResponseEntity.ok().contentType(EVENT_STREAM_UTF8).body(emitter);
    }
}
