package com.curtaincall.payment.infra;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.curtaincall.payment.domain.PaymentGatewayException;
import com.curtaincall.payment.domain.TossPayments;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토스 테스트 모드 구현(spec 6.7, 6.7.3, 결정 0571). prod 프로필에서만 쓴다({@link TossPaymentsConfig}). 실제 돈이 오가지 않게 테스트 키만 받는다({@link TossKeys}).
 *
 * <ul>
 *   <li>승인 {@code POST /v1/payments/confirm}, 결제 취소 {@code POST /v1/payments/{paymentKey}/cancel}(금액이 없으면 전액, 있으면 {@code cancelAmount}로 일부),
 *       조회 {@code GET /v1/payments/orders/{orderId}}, 결제 취소의 '취소할 수 없는 결제' 확인용 결제 키 조회 {@code GET /v1/payments/{paymentKey}}.</li>
 *   <li>인증은 {@code Basic base64(시크릿 키 + ":")}이고, POST에는 토스 멱등 키 헤더({@code Idempotency-Key})를 붙인다(결정 0571의 4번).</li>
 *   <li>시간 제한은 연결 3초·응답 20초이고, 한 호출 안에서 다시 부르지 않는다(결정 0571의 6번). 다시 시도는 화면이 같은 주문으로 다시 보내는 것뿐이다.</li>
 *   <li>토스 응답을 우리 결과로 바꾸는 규칙(결정 0571의 5번, 0581): 승인은 DONE이고 주문 번호·금액이 요청과 같으면 승인. 키 문제(UNAUTHORIZED_KEY,
 *       INVALID_API_KEY)는 우리 설정 오류라 예상하지 못한 오류(500). 같은 요청이 토스에서 처리 중(IDEMPOTENT_REQUEST_PROCESSING, ALREADY_PROCESSING_REQUEST)이면
 *       결과를 모름. 승인의 ALREADY_PROCESSED_PAYMENT는 조회로 판정. 그 밖의 토스 4xx는 거절. 5xx·시간 초과·연결 실패·읽을 수 없는 응답·예상과 다른 200은 결과를 모름.
 *       승인 응답의 isPartialCancelable(일부 취소 가능 여부)을 함께 돌려준다(없으면 null).
 *       결제 취소(결정 0662의 4번): CANCELED·PARTIAL_CANCELED와, 남은 금액이 0이라는 ALREADY_CANCELED_PAYMENT·ALREADY_REFUND_PAYMENT가 취소다.
 *       NOT_CANCELABLE_PAYMENT는 다른 이유로도 오므로 결제를 결제 키로 조회해 남은 금액이 0일 때(CANCELED, 또는 balanceAmount 0)만 취소, 아니면 거절이다(조회 결과를 모르면 결과를 모름).
 *       그 밖의 4xx(NOT_CANCELABLE_AMOUNT, NOT_ALLOWED_PARTIAL_REFUND 등)는 거절이다.</li>
 *   <li>시크릿 키와 인증 헤더 값은 로그·예외 메시지에 남기지 않는다(spec 6.7.5). 로그에는 호출 이름, HTTP 상태, 토스의 오류 코드·설명만 쓴다.</li>
 * </ul>
 */
public class TossPaymentsClient implements TossPayments {

    private static final Logger log = LoggerFactory.getLogger(TossPaymentsClient.class);

    static final URI PRODUCTION_BASE_URL = URI.create("https://api.tosspayments.com");
    static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(3);
    static final Duration READ_TIMEOUT = Duration.ofSeconds(20);

    /** 우리 키가 잘못됨. 예상하지 못한 오류(500)로 끝내고 로그를 남긴다. */
    private static final Set<String> KEY_PROBLEMS = Set.of("UNAUTHORIZED_KEY", "INVALID_API_KEY");
    /** 남은 금액이 0인 결제(이미 취소·환불된 결제). 이 결제의 어느 예매의 몫이든 이미 결제한 사람에게 돌아가 있다(결정 0662 '두 번 환불되지 않는 근거' 5번). */
    private static final Set<String> NOTHING_LEFT_TO_CANCEL = Set.of("ALREADY_CANCELED_PAYMENT", "ALREADY_REFUND_PAYMENT");
    /** 결제 취소의 성공 상태: 전액 취소됨, 일부 취소됨. */
    private static final Set<String> CANCELED_STATUSES = Set.of("CANCELED", "PARTIAL_CANCELED");
    /** 같은 요청이 토스에서 아직 처리 중. 끝내 처리될 수 있으므로 결과를 모름(502)이다. */
    private static final Set<String> IN_PROGRESS = Set.of("IDEMPOTENT_REQUEST_PROCESSING", "ALREADY_PROCESSING_REQUEST");

    private final URI baseUrl;
    private final TossKeys keys;
    private final String authorization;
    private final Duration connectTimeout;
    private final Duration readTimeout;
    private final HttpClient httpClient;
    private final JsonMapper jsonMapper;

    public TossPaymentsClient(URI baseUrl, TossKeys keys, Duration connectTimeout, Duration readTimeout, JsonMapper jsonMapper) {
        this.baseUrl = Objects.requireNonNull(baseUrl);
        this.keys = Objects.requireNonNull(keys);
        this.authorization = "Basic " + Base64.getEncoder().encodeToString((keys.secretKey() + ":").getBytes(StandardCharsets.UTF_8));
        this.connectTimeout = Objects.requireNonNull(connectTimeout);
        this.readTimeout = Objects.requireNonNull(readTimeout);
        this.jsonMapper = Objects.requireNonNull(jsonMapper);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(connectTimeout)
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    /** 운영 설정: 토스 API 주소, 연결 3초, 응답 20초. */
    public static TossPaymentsClient production(TossKeys keys, JsonMapper jsonMapper) {
        return new TossPaymentsClient(PRODUCTION_BASE_URL, keys, CONNECT_TIMEOUT, READ_TIMEOUT, jsonMapper);
    }

    @Override
    public Checkout checkout() {
        return new Checkout(Gateway.TOSS, keys.clientKey());
    }

    @Override
    public ConfirmResult confirm(ConfirmRequest request) {
        Map<String, Object> body = Map.of("paymentKey", request.paymentKey(), "orderId", request.orderId(), "amount", request.amount());
        Reply reply = send("승인", post("/v1/payments/confirm", body, request.idempotencyKey()));
        if (reply.ok()) {
            PaymentBody payment = reply.payment();
            if ("DONE".equals(payment.status()) && request.orderId().equals(payment.orderId())
                    && Long.valueOf(request.amount()).equals(payment.totalAmount())) {
                return ConfirmResult.approved(payment.isPartialCancelable());
            }
            throw unknown("승인", "예상과 다른 승인 응답(상태 " + payment.status() + ")");
        }
        String code = reply.errorCode();
        if ("ALREADY_PROCESSED_PAYMENT".equals(code)) {
            // 같은 토스 멱등 키면 처음 응답이 와서 거의 오지 않는다. 그 주문이 같은 결제 키·금액으로 승인돼 있는지 조회로 판정한다(결정 0571의 5번).
            // 일부 취소 가능 여부는 조회한 결제의 값을 그대로 담는다(결정 0662의 1번, 0674).
            return findApproval(request.orderId())
                    .filter(approval -> approval.paymentKey().equals(request.paymentKey()) && approval.totalAmount() == request.amount())
                    .map(approval -> ConfirmResult.approved(approval.partialCancelable()))
                    .orElse(ConfirmResult.DECLINED);
        }
        log.info("토스 승인 거절: HTTP {} {} {}", reply.status(), code, reply.errorMessage());
        return ConfirmResult.DECLINED;
    }

    @Override
    public CancelResult cancel(CancelRequest request) {
        String path = paymentPath(request.paymentKey()) + "/cancel";
        Map<String, Object> body = request.cancelAmount() == null
                ? Map.of("cancelReason", request.reason())
                : Map.of("cancelReason", request.reason(), "cancelAmount", request.cancelAmount());
        Reply reply = send("결제 취소", post(path, body, request.idempotencyKey()));
        if (reply.ok()) {
            if (CANCELED_STATUSES.contains(reply.payment().status())) {
                return CancelResult.CANCELED;
            }
            throw unknown("결제 취소", "예상과 다른 취소 응답(상태 " + reply.payment().status() + ")");
        }
        String code = reply.errorCode();
        if (NOTHING_LEFT_TO_CANCEL.contains(code)) {
            // 남은 금액이 0이다. 앞선 취소가 토스에서 끝났는데 우리 저장이 되돌려진 경우 등이다(결정 0571의 5번, 0662의 4번).
            return CancelResult.CANCELED;
        }
        if ("NOT_CANCELABLE_PAYMENT".equals(code)) {
            // 토스 문서끼리 '이미 취소된 결제'의 코드가 달라(FAQ는 이 코드) 받는다. 다른 이유로도 오므로 조회해 남은 금액이 0일 때만 취소로 본다.
            return isFullyCanceled(request.paymentKey()) ? CancelResult.CANCELED : CancelResult.DECLINED;
        }
        log.info("토스 결제 취소 거절: HTTP {} {} {}", reply.status(), code, reply.errorMessage());
        return CancelResult.DECLINED;
    }

    /**
     * 결제 키로 조회해({@code GET /v1/payments/{paymentKey}}) 남은 금액이 0인지: 상태가 CANCELED이거나 남은 금액({@code balanceAmount})이 0이면(PARTIAL_CANCELED여도) 그렇다.
     * 토스가 4xx로 답하면(결제 없음 등) 아니다(결정 0662의 4번, 0674).
     *
     * @throws PaymentGatewayException 결과를 모름
     */
    private boolean isFullyCanceled(String paymentKey) {
        Reply reply = send("결제 키 조회", request(paymentPath(paymentKey)).GET().build());
        if (!reply.ok()) {
            log.info("토스 결제 키 조회: HTTP {} {} {}", reply.status(), reply.errorCode(), reply.errorMessage());
            return false;
        }
        PaymentBody payment = reply.payment();
        log.info("토스 결제 취소 거절(NOT_CANCELABLE_PAYMENT) 뒤 조회한 결제 상태: {}, 남은 금액: {}", payment.status(), payment.balanceAmount());
        return "CANCELED".equals(payment.status()) || Long.valueOf(0).equals(payment.balanceAmount());
    }

    private static String paymentPath(String paymentKey) {
        return "/v1/payments/" + URLEncoder.encode(paymentKey, StandardCharsets.UTF_8);
    }

    @Override
    public Optional<Approval> findApproval(String orderId) {
        String path = "/v1/payments/orders/" + URLEncoder.encode(orderId, StandardCharsets.UTF_8);
        Reply reply = send("조회", request(path).GET().build());
        if (reply.ok()) {
            PaymentBody payment = reply.payment();
            if (!"DONE".equals(payment.status())) {
                return Optional.empty();
            }
            if (payment.paymentKey() == null || payment.totalAmount() == null) {
                throw unknown("조회", "결제 키나 금액이 없는 승인 응답");
            }
            return Optional.of(new Approval(payment.paymentKey(), payment.totalAmount(), payment.isPartialCancelable()));
        }
        if (reply.status() == 404) {
            return Optional.empty();
        }
        throw unknown("조회", "HTTP " + reply.status() + " " + reply.errorCode());
    }

    /**
     * 요청을 한 번 보내고 응답을 읽는다. 다시 부르지 않는다. 연결 실패·시간 초과·5xx·읽을 수 없는 응답은 결과를 모름이고, 키 문제는 예상하지 못한 오류,
     * 처리 중은 결과를 모름이다. 그 밖의 4xx는 토스 오류 코드와 함께 돌려준다.
     */
    private Reply send(String call, HttpRequest request) {
        HttpResponse<String> response;
        try {
            response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            // 연결 실패, 시간 초과(HttpTimeoutException) 등. 예외 메시지에는 주소만 있고 헤더는 없다.
            throw unknown(call, "토스에 닿지 못함(" + e.getClass().getSimpleName() + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw unknown(call, "기다리다 중단됨", e);
        }
        int status = response.statusCode();
        if (status >= 200 && status < 300) {
            PaymentBody payment = read(call, response.body(), PaymentBody.class);
            if (payment.status() == null) {
                // 상태가 없는 결제는 읽을 수 없는 응답이다. 승인 전으로 보면 주문 정리가 토스에서 승인된 결제를 놓칠 수 있다.
                throw unknown(call, "상태가 없는 응답");
            }
            return new Reply(status, payment, null);
        }
        if (status < 400 || status >= 500) {
            throw unknown(call, "HTTP " + status);
        }
        ErrorBody error = read(call, response.body(), ErrorBody.class);
        if (error.code() == null) {
            throw unknown(call, "오류 코드가 없는 HTTP " + status);
        }
        if (KEY_PROBLEMS.contains(error.code())) {
            log.error("토스 {} 실패: 키 문제 HTTP {} {} {}", call, status, error.code(), error.message());
            throw new IllegalStateException("토스 " + call + " 실패: 토스페이먼츠 키 문제(" + error.code() + "). 서버 .env의 TOSS_SECRET_KEY를 확인한다.");
        }
        if (IN_PROGRESS.contains(error.code())) {
            throw unknown(call, "같은 요청이 토스에서 처리 중(" + error.code() + ")");
        }
        return new Reply(status, null, error);
    }

    private <T> T read(String call, String body, Class<T> type) {
        try {
            T value = jsonMapper.readValue(body, type);
            if (value == null) {
                throw unknown(call, "빈 응답");
            }
            return value;
        } catch (JacksonException e) {
            throw unknown(call, "읽을 수 없는 응답", e);
        }
    }

    private HttpRequest post(String path, Map<String, Object> body, String idempotencyKey) {
        return request(path)
                .header("Content-Type", "application/json")
                .header("Idempotency-Key", idempotencyKey)
                .POST(HttpRequest.BodyPublishers.ofString(jsonMapper.writeValueAsString(body), StandardCharsets.UTF_8))
                .build();
    }

    private HttpRequest.Builder request(String path) {
        return HttpRequest.newBuilder(baseUrl.resolve(path))
                .timeout(readTimeout)
                .header("Authorization", authorization)
                .header("Accept", "application/json");
    }

    private static PaymentGatewayException unknown(String call, String reason) {
        log.warn("토스 {} 결과를 모름: {}", call, reason);
        return new PaymentGatewayException("토스 " + call + " 결과를 모름: " + reason);
    }

    private static PaymentGatewayException unknown(String call, String reason, Throwable cause) {
        log.warn("토스 {} 결과를 모름: {}", call, reason);
        return new PaymentGatewayException("토스 " + call + " 결과를 모름: " + reason, cause);
    }

    URI baseUrl() {
        return baseUrl;
    }

    Duration connectTimeout() {
        return connectTimeout;
    }

    Duration readTimeout() {
        return readTimeout;
    }

    @Override
    public String toString() {
        return "TossPaymentsClient[" + baseUrl + "]";
    }

    /** 응답 하나: 2xx면 결제 본문, 4xx면 토스 오류 본문. */
    private record Reply(int status, @Nullable PaymentBody body, @Nullable ErrorBody error) {

        boolean ok() {
            return body != null;
        }

        PaymentBody payment() {
            return Objects.requireNonNull(body);
        }

        @Nullable String errorCode() {
            return error == null ? null : error.code();
        }

        @Nullable String errorMessage() {
            return error == null ? null : error.message();
        }
    }

    /** 토스 Payment 객체 중 쓰는 값. isPartialCancelable은 일부 취소 가능 여부(결정 0662의 1번), balanceAmount는 취소할 수 있는 남은 금액이다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record PaymentBody(@Nullable String paymentKey, @Nullable String orderId, @Nullable String status, @Nullable Long totalAmount,
            @JsonProperty("isPartialCancelable") @Nullable Boolean isPartialCancelable, @Nullable Long balanceAmount) {
    }

    /** 토스 오류 응답 {@code { code, message }}. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorBody(@Nullable String code, @Nullable String message) {
    }
}
