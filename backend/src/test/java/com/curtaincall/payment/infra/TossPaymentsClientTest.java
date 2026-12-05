package com.curtaincall.payment.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;

import com.curtaincall.payment.domain.PaymentGatewayException;
import com.curtaincall.payment.domain.TossPayments.Approval;
import com.curtaincall.payment.domain.TossPayments.CancelRequest;
import com.curtaincall.payment.domain.TossPayments.CancelResult;
import com.curtaincall.payment.domain.TossPayments.Checkout;
import com.curtaincall.payment.domain.TossPayments.ConfirmRequest;
import com.curtaincall.payment.domain.TossPayments.ConfirmResult;
import com.curtaincall.payment.domain.TossPayments.Gateway;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import tools.jackson.databind.json.JsonMapper;

/**
 * 토스 구현(prod, 결정 0571)의 요청 모양과 토스 응답을 우리 결과로 바꾸는 규칙을 가짜 HTTP 서버(JDK HttpServer)로 본다. 실제 토스는 부르지 않는다(결정 0555).
 *
 * <ul>
 *   <li>요청: 주소, Basic 인증(base64(시크릿 키 + ":")), JSON 본문, 토스 멱등 키 헤더.</li>
 *   <li>응답: 승인은 DONE이고 주문 번호·금액이 같으면 승인, 키 문제는 예상하지 못한 오류(500), 처리 중은 결과 모름, 이미 처리된 결제는 조회로 판정,
 *       그 밖의 4xx는 거절, 5xx·시간 초과·연결 실패·읽을 수 없는 응답은 결과 모름(502). 결제 취소는 CANCELED·이미 취소됨을 취소로.</li>
 *   <li>한 호출 안에서 다시 부르지 않고, 시간 제한은 연결 3초·응답 20초다. 시크릿 키는 로그와 예외 메시지에 남기지 않는다.</li>
 * </ul>
 */
class TossPaymentsClientTest {

    private static final String CLIENT_KEY = "test_ck_client0123456789";
    private static final String SECRET_KEY = "test_sk_secret9876543210";
    private static final String BASIC = "Basic " + Base64.getEncoder().encodeToString((SECRET_KEY + ":").getBytes(StandardCharsets.UTF_8));
    private static final String ORDER_ID = "c3f1a9e2-6b7d-4e0a-9f12-3a4b5c6d7e8f";
    private static final ConfirmRequest CONFIRM = new ConfirmRequest(ORDER_ID, "tgen_key/1?#", 60000, "confirm-" + ORDER_ID);
    private static final CancelRequest CANCEL = new CancelRequest("tgen_key/1?#", "예매 취소", "cancel-9");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private HttpServer server;
    private final Deque<Response> responses = new ArrayDeque<>();
    private final List<Recorded> received = new ArrayList<>();
    private ListAppender<ILoggingEvent> logs;
    private TossPaymentsClient client;

    private record Response(int status, String body, long delayMillis) {
    }

    private record Recorded(String method, String path, Map<String, List<String>> headers, String body) {
        String header(String name) {
            return headers.entrySet().stream().filter(e -> e.getKey().equalsIgnoreCase(name)).map(e -> e.getValue().getFirst())
                    .findFirst().orElse(null);
        }
    }

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        client = newClient(Duration.ofSeconds(3), Duration.ofSeconds(2));
        logs = new ListAppender<>();
        logs.start();
        ((Logger) LoggerFactory.getLogger(TossPaymentsClient.class)).addAppender(logs);
    }

    @AfterEach
    void stopServer() {
        ((Logger) LoggerFactory.getLogger(TossPaymentsClient.class)).detachAppender(logs);
        server.stop(0);
    }

    private TossPaymentsClient newClient(Duration connect, Duration read) {
        return new TossPaymentsClient(URI.create("http://127.0.0.1:" + server.getAddress().getPort()),
                TossKeys.of(CLIENT_KEY, SECRET_KEY), connect, read, JSON);
    }

    private synchronized void handle(HttpExchange exchange) throws IOException {
        received.add(new Recorded(exchange.getRequestMethod(), exchange.getRequestURI().getRawPath(), Map.copyOf(exchange.getRequestHeaders()),
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8)));
        Response response = responses.isEmpty() ? new Response(500, "{}", 0) : responses.poll();
        if (response.delayMillis() > 0) {
            try {
                Thread.sleep(response.delayMillis());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(response.status(), bytes.length == 0 ? -1 : bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void respond(int status, String body) {
        responses.add(new Response(status, body, 0));
    }

    private static String payment(String status, String orderId, long totalAmount) {
        return "{\"mId\":\"tosspayments\",\"paymentKey\":\"tgen_key/1?#\",\"orderId\":\"" + orderId + "\",\"status\":\"" + status
                + "\",\"totalAmount\":" + totalAmount + ",\"method\":\"카드\",\"approvedAt\":\"2026-12-02T14:03:12+09:00\"}";
    }

    private static String error(String code) {
        return "{\"code\":\"" + code + "\",\"message\":\"토스가 준 설명\"}";
    }

    @Test
    @DisplayName("결제창은 토스(TOSS)이고 화면용 키를 준다")
    void checkoutIsToss() {
        assertThat(client.checkout()).isEqualTo(new Checkout(Gateway.TOSS, CLIENT_KEY));
    }

    @Test
    @DisplayName("R5: 승인은 POST /v1/payments/confirm에 Basic 인증, JSON 본문(paymentKey, orderId, amount), 토스 멱등 키 confirm-{주문 번호}를 붙인다")
    void confirmRequestShape() throws Exception {
        respond(200, payment("DONE", ORDER_ID, 60000));

        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(null));

        assertThat(received).hasSize(1);
        Recorded request = received.getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1/payments/confirm");
        assertThat(request.header("Authorization")).isEqualTo(BASIC);
        assertThat(request.header("Idempotency-Key")).isEqualTo("confirm-" + ORDER_ID);
        assertThat(request.header("Content-Type")).startsWith("application/json");
        assertThat(JSON.readValue(request.body(), Map.class))
                .isEqualTo(Map.of("paymentKey", "tgen_key/1?#", "orderId", ORDER_ID, "amount", 60000));
    }

    @Test
    @DisplayName("R5: 결제 취소는 POST /v1/payments/{결제 키}/cancel(결제 키는 경로에 맞게 인코딩)에 cancelReason만 보내고(금액 없음 = 전액) 토스 멱등 키 cancel-{결제 id}를 붙인다")
    void cancelRequestShape() throws Exception {
        respond(200, payment("CANCELED", ORDER_ID, 60000));

        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.CANCELED);

        Recorded request = received.getFirst();
        assertThat(request.method()).isEqualTo("POST");
        assertThat(request.path()).isEqualTo("/v1/payments/tgen_key%2F1%3F%23/cancel");
        assertThat(request.header("Authorization")).isEqualTo(BASIC);
        assertThat(request.header("Idempotency-Key")).isEqualTo("cancel-9");
        assertThat(JSON.readValue(request.body(), Map.class)).isEqualTo(Map.of("cancelReason", "예매 취소"));
    }

    @Test
    @DisplayName("조회는 GET /v1/payments/orders/{주문 번호}에 Basic 인증만 붙이고, DONE이면 그 결제(결제 키, 금액), 그 밖의 상태·없는 결제(404)면 없음이다")
    void lookup() {
        respond(200, payment("DONE", ORDER_ID, 60000));
        respond(200, payment("CANCELED", ORDER_ID, 60000));
        respond(200, payment("EXPIRED", ORDER_ID, 60000));
        respond(404, error("NOT_FOUND_PAYMENT"));

        assertThat(client.findApproval(ORDER_ID)).contains(new Approval("tgen_key/1?#", 60000));
        assertThat(client.findApproval(ORDER_ID)).isEmpty();
        assertThat(client.findApproval(ORDER_ID)).isEmpty();
        assertThat(client.findApproval(ORDER_ID)).isEmpty();

        Recorded request = received.getFirst();
        assertThat(request.method()).isEqualTo("GET");
        assertThat(request.path()).isEqualTo("/v1/payments/orders/" + ORDER_ID);
        assertThat(request.header("Authorization")).isEqualTo(BASIC);
        assertThat(request.header("Idempotency-Key")).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"REJECT_CARD_COMPANY", "REJECT_CARD_PAYMENT", "NOT_FOUND_PAYMENT_SESSION", "INVALID_REQUEST", "PROVIDER_ERROR"})
    @DisplayName("승인의 그 밖의 토스 4xx(카드 거절, 인증 만료 등)는 거절이다")
    void confirmDeclined(String code) {
        respond(code.startsWith("REJECT") ? 403 : code.startsWith("NOT_FOUND") ? 404 : 400, error(code));

        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.DECLINED);
        assertThat(received).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"UNAUTHORIZED_KEY", "INVALID_API_KEY"})
    @DisplayName("키 문제는 우리 설정 오류라 예상하지 못한 오류(500)이고, 승인·취소·조회 모두 같다")
    void keyProblemIsUnexpected(String code) {
        int status = code.equals("UNAUTHORIZED_KEY") ? 401 : 400;
        respond(status, error(code));
        respond(status, error(code));
        respond(status, error(code));

        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> client.findApproval(ORDER_ID)).isInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"IDEMPOTENT_REQUEST_PROCESSING", "ALREADY_PROCESSING_REQUEST"})
    @DisplayName("같은 요청이 토스에서 아직 처리 중이면(처리 중 응답) 결과를 모른다(502). 거절로 보면 토스가 끝내 승인한 결제를 놓친다(결정 0581)")
    void inProgressIsUnknown(String code) {
        respond(code.startsWith("IDEMPOTENT") ? 409 : 400, error(code));
        respond(code.startsWith("IDEMPOTENT") ? 409 : 400, error(code));

        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("승인의 '이미 처리된 결제'는 조회로 그 주문이 같은 결제 키·금액으로 DONE이면 승인, 아니면 거절이다")
    void alreadyProcessedIsJudgedByLookup() {
        respond(400, error("ALREADY_PROCESSED_PAYMENT"));
        respond(200, payment("DONE", ORDER_ID, 60000));
        respond(400, error("ALREADY_PROCESSED_PAYMENT"));
        respond(200, payment("DONE", ORDER_ID, 50000));
        respond(400, error("ALREADY_PROCESSED_PAYMENT"));
        respond(404, error("NOT_FOUND_PAYMENT"));

        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(null));
        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.DECLINED);
        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.DECLINED);
        assertThat(received).extracting(Recorded::method).containsExactly("POST", "GET", "POST", "GET", "POST", "GET");
    }

    @Test
    @DisplayName("승인의 '이미 처리된 결제'가 승인이면 조회한 결제의 isPartialCancelable(일부 취소 가능 여부)을 함께 돌려주고, 없으면 null이다. 조회 결과에도 담긴다")
    void alreadyProcessedCarriesPartialCancelable() {
        for (String flag : new String[] {",\"isPartialCancelable\":false}", ",\"isPartialCancelable\":true}", "}"}) {
            respond(400, error("ALREADY_PROCESSED_PAYMENT"));
            respond(200, payment("DONE", ORDER_ID, 60000).replace("}", flag));
        }
        respond(200, payment("DONE", ORDER_ID, 60000).replace("}", ",\"isPartialCancelable\":false}"));

        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(false));
        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(true));
        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(null));
        assertThat(client.findApproval(ORDER_ID)).contains(new Approval("tgen_key/1?#", 60000, false));
    }

    @Test
    @DisplayName("승인의 '이미 처리된 결제'는 조회한 결제의 결제 키가 요청과 다르면 거절이다(다른 결제창의 승인으로 예매를 만들지 않는다)")
    void alreadyProcessedWithOtherPaymentKeyIsDeclined() {
        respond(400, error("ALREADY_PROCESSED_PAYMENT"));
        respond(200, payment("DONE", ORDER_ID, 60000).replace("tgen_key/1?#", "tgen_other"));

        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.DECLINED);
    }

    @Test
    @DisplayName("조회가 결제 키나 금액이 없는 DONE을 주거나, 없음(404) 밖의 4xx를 주면 결과를 모른다(정리가 승인된 결제를 닫지 않게)")
    void lookupUnknowns() {
        respond(200, "{\"orderId\":\"" + ORDER_ID + "\",\"status\":\"DONE\",\"totalAmount\":60000}");
        respond(200, "{\"paymentKey\":\"tgen_key\",\"orderId\":\"" + ORDER_ID + "\",\"status\":\"DONE\"}");
        respond(400, error("INVALID_REQUEST"));
        respond(403, error("FORBIDDEN_REQUEST"));

        for (int i = 0; i < 4; i++) {
            assertThatThrownBy(() -> client.findApproval(ORDER_ID)).as("응답 %d", i).isInstanceOf(PaymentGatewayException.class);
        }
    }

    @ParameterizedTest(name = "HTTP {0}")
    @ValueSource(ints = {300, 302, 304, 399})
    @DisplayName("3xx(리다이렉트는 따르지 않는다)는 본문이 승인처럼 보여도 결과를 모른다")
    void redirectIsUnknown(int status) {
        respond(status, payment("DONE", ORDER_ID, 60000));
        respond(status, error("REJECT_CARD_COMPANY"));

        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("오류 코드가 없는 JSON 4xx와 본문이 JSON null인 2xx는 결과를 모른다(예상하지 못한 오류로 끝나지 않는다)")
    void codelessErrorAndNullBodyAreUnknown() {
        respond(400, "{\"message\":\"코드 없음\"}");
        respond(200, "null");
        respond(400, "null");

        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("기다리던 스레드가 중단되면 결과를 모르고, 스레드의 중단 표시를 되살린다")
    void interruptedIsUnknownAndKeepsInterruptFlag() {
        responses.add(new Response(200, payment("DONE", ORDER_ID, 60000), 1000));
        Thread.currentThread().interrupt();
        try {
            assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
            assertThat(Thread.currentThread().isInterrupted()).isTrue();
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    @DisplayName("승인 응답이 DONE이 아니거나 주문 번호·금액이 요청과 다르면 결과를 모른다(502, 주문은 READY로 남아 정리가 조회한다)")
    void unexpectedApprovalIsUnknown() {
        respond(200, payment("IN_PROGRESS", ORDER_ID, 60000));
        respond(200, payment("DONE", "other-order", 60000));
        respond(200, payment("DONE", ORDER_ID, 59999));

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        }
    }

    @Test
    @DisplayName("결제 취소의 '이미 취소된 결제'는 취소로 보고, 그 밖의 토스 4xx는 거절, CANCELED·PARTIAL_CANCELED가 아닌 200은 결과를 모른다")
    void cancelResults() {
        respond(400, error("ALREADY_CANCELED_PAYMENT"));
        respond(403, error("FORBIDDEN_CONSECUTIVE_REQUEST"));
        respond(200, payment("DONE", ORDER_ID, 60000));

        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.CANCELED);
        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.DECLINED);
        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(PaymentGatewayException.class);
        assertThat(received).as("조회 없이 한 번씩").extracting(Recorded::method).containsExactly("POST", "POST", "POST");
    }

    @Test
    @DisplayName("R9: 나뉜 예매의 결제 취소는 본문에 cancelReason과 cancelAmount(그 예매의 금액)를 보내고, 일부 취소됨(PARTIAL_CANCELED)과 전액 취소됨(CANCELED)은 취소다")
    void partialCancelRequestShape() throws Exception {
        respond(200, payment("PARTIAL_CANCELED", ORDER_ID, 120000));
        respond(200, payment("CANCELED", ORDER_ID, 120000));
        CancelRequest partial = new CancelRequest("tgen_key/1?#", "예매 취소", "cancel-9-r12", 60000L);

        assertThat(client.cancel(partial)).isEqualTo(CancelResult.CANCELED);
        assertThat(client.cancel(partial)).isEqualTo(CancelResult.CANCELED);

        Recorded request = received.getFirst();
        assertThat(request.path()).isEqualTo("/v1/payments/tgen_key%2F1%3F%23/cancel");
        assertThat(request.header("Idempotency-Key")).isEqualTo("cancel-9-r12");
        assertThat(JSON.readValue(request.body(), Map.class)).isEqualTo(Map.of("cancelReason", "예매 취소", "cancelAmount", 60000));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"ALREADY_CANCELED_PAYMENT", "ALREADY_REFUND_PAYMENT"})
    @DisplayName("R9: 결제에 남은 금액이 0이라는 응답(이미 취소·환불된 결제)은 일부 취소에서도 취소다(결정 0662의 4번)")
    void nothingLeftIsCanceled(String code) {
        respond(400, error(code));

        assertThat(client.cancel(new CancelRequest("tgen_key/1?#", "예매 취소", "cancel-9-r12", 60000L))).isEqualTo(CancelResult.CANCELED);
        assertThat(received).hasSize(1);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"NOT_CANCELABLE_AMOUNT", "NOT_ALLOWED_PARTIAL_REFUND", "FORBIDDEN_CONSECUTIVE_REQUEST", "INVALID_REQUEST"})
    @DisplayName("R9: 일부 취소의 그 밖의 토스 4xx(남은 금액보다 큼, 일부 취소가 안 되는 결제, 연속 요청 등)는 거절이다")
    void partialCancelDeclined(String code) {
        respond(code.startsWith("FORBIDDEN") ? 403 : 400, error(code));

        assertThat(client.cancel(new CancelRequest("tgen_key/1?#", "예매 취소", "cancel-9-r12", 60000L))).isEqualTo(CancelResult.DECLINED);
        assertThat(received).hasSize(1);
    }

    @Test
    @DisplayName("R9: NOT_CANCELABLE_PAYMENT는 결제 키로 조회해(GET /v1/payments/{결제 키}) CANCELED(남은 금액 0)면 취소, 일부 취소됨·승인·없음이면 거절이다")
    void notCancelableIsJudgedByPaymentLookup() {
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(200, payment("CANCELED", ORDER_ID, 120000));
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(200, payment("PARTIAL_CANCELED", ORDER_ID, 120000));
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(200, payment("DONE", ORDER_ID, 120000));
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(404, error("NOT_FOUND_PAYMENT"));

        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.CANCELED);
        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.DECLINED);
        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.DECLINED);
        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.DECLINED);

        Recorded lookup = received.get(1);
        assertThat(lookup.method()).isEqualTo("GET");
        assertThat(lookup.path()).isEqualTo("/v1/payments/tgen_key%2F1%3F%23");
        assertThat(lookup.header("Authorization")).isEqualTo(BASIC);
        assertThat(lookup.header("Idempotency-Key")).isNull();
        assertThat(received).extracting(Recorded::method).containsExactly("POST", "GET", "POST", "GET", "POST", "GET", "POST", "GET");
    }

    @Test
    @DisplayName("R9: NOT_CANCELABLE_PAYMENT 뒤 조회의 결과를 모르면(5xx) 결제 취소도 결과를 모른다(502)")
    void notCancelableWithUnknownLookupIsUnknown() {
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(500, "{}");

        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("R9: NOT_CANCELABLE_PAYMENT 뒤 조회한 결제의 남은 금액(balanceAmount)이 0이면 상태가 PARTIAL_CANCELED여도 취소다. 남은 금액이 있으면 거절이다")
    void notCancelableWithZeroBalanceIsCanceled() {
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(200, payment("PARTIAL_CANCELED", ORDER_ID, 120000).replace("}", ",\"balanceAmount\":0}"));
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(200, payment("PARTIAL_CANCELED", ORDER_ID, 120000).replace("}", ",\"balanceAmount\":60000}"));
        respond(403, error("NOT_CANCELABLE_PAYMENT"));
        respond(200, payment("CANCELED", ORDER_ID, 120000).replace("}", ",\"balanceAmount\":0}"));

        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.CANCELED);
        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.DECLINED);
        assertThat(client.cancel(CANCEL)).isEqualTo(CancelResult.CANCELED);
    }

    @Test
    @DisplayName("승인 응답의 isPartialCancelable(일부 취소 가능 여부)을 함께 돌려주고, 없으면 null이다(결정 0662의 1번)")
    void confirmReturnsPartialCancelable() {
        respond(200, payment("DONE", ORDER_ID, 60000).replace("}", ",\"isPartialCancelable\":true}"));
        respond(200, payment("DONE", ORDER_ID, 60000).replace("}", ",\"isPartialCancelable\":false}"));
        respond(200, payment("DONE", ORDER_ID, 60000));

        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(true));
        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(false));
        assertThat(client.confirm(CONFIRM)).isEqualTo(ConfirmResult.approved(null));
    }

    @ParameterizedTest(name = "HTTP {0}")
    @ValueSource(ints = {500, 502, 503, 504})
    @DisplayName("토스 5xx는 결과를 모르고(502) 한 번만 부른다(자동으로 다시 부르지 않는다)")
    void serverErrorIsUnknownAndNotRetried(int status) {
        respond(status, error("FAILED_INTERNAL_SYSTEM_PROCESSING"));
        respond(status, error("FAILED_INTERNAL_SYSTEM_PROCESSING"));
        respond(status, error("FAILED_INTERNAL_SYSTEM_PROCESSING"));

        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.findApproval(ORDER_ID)).isInstanceOf(PaymentGatewayException.class);
        assertThat(received).hasSize(3);
    }

    @Test
    @DisplayName("읽을 수 없는 응답(JSON이 아닌 200, code가 없는 4xx)은 결과를 모른다(502)")
    void unreadableIsUnknown() {
        respond(200, "<html>점검 중</html>");
        respond(400, "<html>잘못된 요청</html>");
        respond(200, "{}");

        assertThatThrownBy(() -> client.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.cancel(CANCEL)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> client.findApproval(ORDER_ID)).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("응답 시간 제한이 지나면 결과를 모르고(502) 다시 부르지 않는다(제한을 짧게 둔 클라이언트로 본다)")
    void readTimeoutIsUnknownAndNotRetried() {
        TossPaymentsClient impatient = newClient(Duration.ofSeconds(3), Duration.ofMillis(300));
        responses.add(new Response(200, payment("DONE", ORDER_ID, 60000), 1500));

        assertThatThrownBy(() -> impatient.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThat(received).hasSize(1);
    }

    @Test
    @DisplayName("연결 실패는 결과를 모른다(502)")
    void connectionFailureIsUnknown() throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        TossPaymentsClient unreachable = new TossPaymentsClient(URI.create("http://127.0.0.1:" + closedPort), TossKeys.of(CLIENT_KEY, SECRET_KEY),
                Duration.ofSeconds(1), Duration.ofSeconds(1), JSON);

        assertThatThrownBy(() -> unreachable.confirm(CONFIRM)).isInstanceOf(PaymentGatewayException.class);
        assertThatThrownBy(() -> unreachable.findApproval(ORDER_ID)).isInstanceOf(PaymentGatewayException.class);
    }

    @Test
    @DisplayName("운영 설정은 토스 API 주소(https://api.tosspayments.com), 연결 3초·응답 20초다(결정 0571의 6번)")
    void productionSettings() {
        TossPaymentsClient production = TossPaymentsClient.production(TossKeys.of(CLIENT_KEY, SECRET_KEY), JSON);

        assertThat(production.baseUrl()).isEqualTo(URI.create("https://api.tosspayments.com"));
        assertThat(production.connectTimeout()).isEqualTo(Duration.ofSeconds(3));
        assertThat(production.readTimeout()).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    @DisplayName("서버용 키(시크릿 키)와 그 인증 헤더 값은 로그와 예외 메시지에 남지 않는다(토스가 거절·오류를 줄 때 포함)")
    void secretKeyNeverLeaks() throws IOException {
        String encoded = BASIC.substring("Basic ".length());
        respond(401, error("UNAUTHORIZED_KEY"));
        respond(403, error("REJECT_CARD_COMPANY"));
        respond(500, error("FAILED_INTERNAL_SYSTEM_PROCESSING"));
        respond(200, "깨진 응답");
        respond(409, error("IDEMPOTENT_REQUEST_PROCESSING"));
        List<String> messages = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            try {
                client.confirm(CONFIRM);
            } catch (RuntimeException e) {
                for (Throwable t = e; t != null; t = t.getCause()) {
                    messages.add(String.valueOf(t.getMessage()));
                }
            }
        }
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        try {
            new TossPaymentsClient(URI.create("http://127.0.0.1:" + closedPort), TossKeys.of(CLIENT_KEY, SECRET_KEY), Duration.ofSeconds(1),
                    Duration.ofSeconds(1), JSON).cancel(CANCEL);
        } catch (RuntimeException e) {
            messages.add(String.valueOf(e.getMessage()));
        }

        List<String> logged = logs.list.stream().map(ILoggingEvent::getFormattedMessage).toList();
        assertThat(logged).as("토스 오류는 로그에 남긴다").isNotEmpty();
        assertThat(String.join("\n", logged) + String.join("\n", messages))
                .doesNotContain(SECRET_KEY)
                .doesNotContain(encoded);
        assertThat(TossKeys.of(CLIENT_KEY, SECRET_KEY).toString()).doesNotContain(SECRET_KEY);
        assertThat(client.toString()).startsWith("TossPaymentsClient[http://127.0.0.1:").doesNotContain(SECRET_KEY).doesNotContain(encoded);
    }
}
