package com.curtaincall.seatevent.api;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Set;

import org.springframework.http.MediaType;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter.DataWithMediaType;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.curtaincall.seatevent.application.SeatEventSink;

/**
 * 좌석 알림 연결 하나(SseEmitter)에 SSE 덩어리를 쓴다. 덩어리는 명세의 글자 그대로(spec 6.16) 쓴다: SseEmitter의 이벤트 빌더는
 * {@code event:seats}처럼 콜론 뒤 공백 없이 쓰므로 쓰지 않고, 만든 글자를 그대로 내보낸다.
 *
 * <p>쓰기가 실패하면(IOException: 화면이 닫힘, 또는 이미 끝난 응답) false를 돌려준다. 그 뒤에는 응답을 직접 끝내지 않는다. 서블릿 컨테이너가 오류를 알려
 * Spring MVC가 응답을 마무리한다(ResponseBodyEmitter#send 설명).
 */
final class EmitterSink implements SeatEventSink {

    private static final MediaType TEXT_UTF8 = new MediaType(MediaType.TEXT_PLAIN, StandardCharsets.UTF_8);

    private final SseEmitter emitter;
    private volatile boolean failed;

    EmitterSink(SseEmitter emitter) {
        this.emitter = emitter;
    }

    @Override
    public boolean send(String frame) {
        if (failed) {
            return false;
        }
        try {
            emitter.send(Set.of(new DataWithMediaType(frame, TEXT_UTF8)));
            return true;
        } catch (IOException | IllegalStateException ex) {
            failed = true;
            return false;
        }
    }

    @Override
    public void close() {
        if (!failed) {
            emitter.complete();
        }
    }
}
