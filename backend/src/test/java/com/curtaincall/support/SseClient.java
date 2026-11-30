package com.curtaincall.support;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.jspecify.annotations.Nullable;

import com.jayway.jsonpath.JsonPath;

/**
 * 좌석 알림(SSE, spec 6.16)을 실제 HTTP로 받는 시험용 클라이언트. 연결마다 TCP 연결을 따로 열고, 받은 줄을 빈 줄까지 모아 SSE 덩어리({@link Frame})로 넘긴다.
 *
 * <p>덩어리는 받은 순서대로 꺼낸다. 알림이 '오지 않음'은 기다려 보지 않고, 뒤에 일으킨 다른 변경의 알림이 먼저 오는지로 확인한다(결정 0443).
 * {@link #close()}는 TCP 연결을 끊는다(화면을 닫은 것과 같다).
 */
public final class SseClient implements AutoCloseable {

    /** 기본으로 한 덩어리를 기다리는 시간. 알림은 보통 수십 ms 안에 온다. */
    public static final Duration WAIT = Duration.ofSeconds(10);

    /** SSE 덩어리 하나: 받은 글자 그대로(raw)와 주석·event·data 값. 응답이 끝났으면 {@link #END}. */
    public record Frame(String raw, @Nullable String comment, @Nullable String event, @Nullable String data) {

        public boolean isComment() {
            return comment != null && event == null && data == null;
        }
    }

    /** 응답(연결)이 끝났다. */
    public static final Frame END = new Frame("", null, null, null);

    private final HttpClient client;
    private final HttpResponse<InputStream> response;
    private final BlockingQueue<Frame> frames = new LinkedBlockingQueue<>();
    private final List<Frame> received = new ArrayList<>();
    private final @Nullable Thread reader;

    private SseClient(HttpClient client, HttpResponse<InputStream> response) {
        this.client = client;
        this.response = response;
        if (response.statusCode() == 200) {
            this.reader = Thread.ofVirtual().name("sse-client-reader").start(this::readFrames);
        } else {
            this.reader = null;
        }
    }

    /** localhost:port의 path로 {@code Accept: text/event-stream} 요청을 보내고 응답 헤더를 받을 때까지 기다린다. headers는 이름·값을 번갈아 준다. */
    public static SseClient connect(int port, String path, String... headers) {
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(WAIT).build();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path))
                .header("Accept", "text/event-stream")
                .GET();
        for (int i = 0; i < headers.length; i += 2) {
            request.header(headers[i], headers[i + 1]);
        }
        try {
            return new SseClient(client, client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream()));
        } catch (IOException e) {
            client.shutdownNow();
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            client.shutdownNow();
            throw new IllegalStateException(e);
        }
    }

    public int status() {
        return response.statusCode();
    }

    public HttpHeaders headers() {
        return response.headers();
    }

    /** 200이 아닌 응답의 본문 전체(오류의 ProblemDetail). */
    public String body() {
        if (reader != null) {
            throw new IllegalStateException("스트림 응답의 본문은 덩어리로 읽는다");
        }
        try (InputStream in = response.body()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** 다음 덩어리(주석 포함). timeout 안에 없으면 null, 응답이 끝났으면 {@link #END}. */
    public @Nullable Frame nextFrame(Duration timeout) {
        try {
            Frame frame = frames.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
            if (frame != null && frame != END) {
                received.add(frame);
            }
            if (frame == END) {
                frames.add(END); // 다음에 읽어도 끝이다.
            }
            return frame;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    /** 주석 줄을 건너뛴 다음 이벤트. timeout 안에 없거나 응답이 끝나면 실패한다. */
    public Frame nextEvent(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            Frame frame = nextFrame(Duration.ofNanos(Math.max(0, deadline - System.nanoTime())));
            if (frame == null) {
                throw new AssertionError(timeout + " 안에 이벤트가 오지 않았다. 받은 덩어리: " + received);
            }
            if (frame == END) {
                throw new AssertionError("이벤트를 기다리는 동안 응답이 끝났다. 받은 덩어리: " + received);
            }
            if (!frame.isComment()) {
                return frame;
            }
        }
    }

    /** 다음 이벤트가 seats이면 그 좌석(id → 상태, 받은 순서). */
    public Map<Long, String> nextSeats() {
        Frame frame = nextEvent(WAIT);
        if (!"seats".equals(frame.event())) {
            throw new AssertionError("seats 이벤트가 아니다: " + frame);
        }
        return seats(frame);
    }

    /** seats 이벤트의 data를 좌석 id → 상태(받은 순서)로 읽는다. */
    public static Map<Long, String> seats(Frame frame) {
        List<Number> ids = JsonPath.read(frame.data(), "$.seats[*].id");
        List<String> statuses = JsonPath.read(frame.data(), "$.seats[*].status");
        Map<Long, String> seats = new LinkedHashMap<>();
        for (int i = 0; i < ids.size(); i++) {
            seats.put(ids.get(i).longValue(), statuses.get(i));
        }
        return seats;
    }

    /** 다음 주석 줄의 글자(': ' 뒤). 주석이 아닌 덩어리가 먼저 오면 실패한다. */
    public String nextComment(Duration timeout) {
        Frame frame = nextFrame(timeout);
        if (frame == null || frame == END || !frame.isComment()) {
            throw new AssertionError("주석 줄이 아니다: " + frame + ", 받은 덩어리: " + received);
        }
        return frame.comment();
    }

    /** 응답이 끝날 때까지 남은 덩어리를 읽어 돌려준다(주석 포함). timeout 안에 끝나지 않으면 실패한다. */
    public List<Frame> awaitEnd(Duration timeout) {
        List<Frame> rest = new ArrayList<>();
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            Frame frame = nextFrame(Duration.ofNanos(Math.max(0, deadline - System.nanoTime())));
            if (frame == null) {
                throw new AssertionError(timeout + " 안에 응답이 끝나지 않았다. 받은 덩어리: " + received);
            }
            if (frame == END) {
                return rest;
            }
            rest.add(frame);
        }
    }

    /** 지금까지 꺼낸 덩어리(주석 포함, END 제외). */
    public List<Frame> received() {
        return List.copyOf(received);
    }

    /** TCP 연결을 끊는다. */
    @Override
    public void close() {
        try {
            response.body().close();
        } catch (IOException e) {
            // 이미 끊겼다.
        }
        client.shutdownNow();
        if (reader != null) {
            reader.interrupt();
        }
    }

    private void readFrames() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
            List<String> lines = new ArrayList<>();
            String line;
            while ((line = in.readLine()) != null) {
                if (line.isEmpty()) {
                    if (!lines.isEmpty()) {
                        frames.add(parse(lines));
                        lines = new ArrayList<>();
                    }
                } else {
                    lines.add(line);
                }
            }
        } catch (IOException e) {
            // 연결이 끊겼다. 아래에서 끝을 알린다.
        } finally {
            frames.add(END);
        }
    }

    private static Frame parse(List<String> lines) {
        String comment = null;
        String event = null;
        StringBuilder data = null;
        for (String line : lines) {
            if (line.startsWith(":")) {
                comment = stripOneSpace(line.substring(1));
                continue;
            }
            int colon = line.indexOf(':');
            String field = colon < 0 ? line : line.substring(0, colon);
            String value = colon < 0 ? "" : stripOneSpace(line.substring(colon + 1));
            switch (field) {
                case "event" -> event = value;
                case "data" -> data = data == null ? new StringBuilder(value) : data.append('\n').append(value);
                default -> throw new AssertionError("모르는 SSE 필드(id·retry 등은 보내지 않는다): " + line);
            }
        }
        return new Frame(String.join("\n", lines) + "\n\n", comment, event, data == null ? null : data.toString());
    }

    private static String stripOneSpace(String value) {
        return value.startsWith(" ") ? value.substring(1) : value;
    }
}
