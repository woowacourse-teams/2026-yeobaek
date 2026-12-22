package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import tools.jackson.databind.json.JsonMapper;
import yeobaek.backend.comment.domain.vo.CommentContent;

class OpenAiCommentClientTest {

    private static final Duration READ_TIMEOUT = Duration.ofMillis(300);
    private static final AiReplyPrompt REPLY_PROMPT = new AiReplyPrompt(
            "지침", "책", List.of("저자"), "문장", List.of("문단"), "질문");
    private static final AiAutoCommentPrompt AUTO_COMMENT_PROMPT = new AiAutoCommentPrompt(
            "지침", "책", List.of("저자"), null, List.of(List.of("문장")));

    private final CountDownLatch releaseResponse = new CountDownLatch(1);
    private HttpServer provider;
    private volatile int status;
    private volatile String body;
    private volatile boolean delayed;
    private volatile Map<String, String> headers = Map.of();
    private volatile String receivedBody;

    @BeforeEach
    void startProvider() throws IOException {
        provider = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        provider.createContext("/v1/responses", this::respond);
        provider.start();
    }

    @AfterEach
    void stopProvider() {
        releaseResponse.countDown();
        provider.stop(0);
    }

    @Test
    @DisplayName("완료된 응답의 출력 문장을 답변으로 쓴다")
    void returnsCompletedOutputText() {
        respondWith(200, completed("""
                {"type":"output_text","text":"함께 생각해 봅시다."}"""));

        assertThat(client().generateReply(REPLY_PROMPT)).isEqualTo(new CommentContent("함께 생각해 봅시다."));
    }

    @Test
    @DisplayName("추론 없이 답하도록 요청한다")
    void requestsWithoutReasoning() {
        respondWith(200, completed("""
                {"type":"output_text","text":"답변"}"""));

        client().generateReply(REPLY_PROMPT);

        assertThat(receivedBody).contains("\"reasoning\":{\"effort\":\"none\"}");
    }

    @Nested
    @DisplayName("응답을 받지 못한 실패")
    class Transport {

        @Test
        @DisplayName("응답을 기다리다 타임아웃되면 요청이 처리됐을 수 있는 실패로 구분한다")
        void responseTimeoutIsNoResponse() {
            delayed = true;
            respondWith(200, completed("""
                    {"type":"output_text","text":"늦은 답변"}"""));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.NO_RESPONSE);
        }

        @Test
        @DisplayName("연결할 수 없으면 요청이 전달되지 않은 실패로 구분한다")
        void connectionRefusedIsNotSent() throws IOException {
            int closedPort;
            try (var socket = new ServerSocket(0)) {
                closedPort = socket.getLocalPort();
            }
            var unreachable = new OpenAiCommentClient("test-key", "model", "http://localhost:" + closedPort, READ_TIMEOUT);

            assertFailure(() -> unreachable.generateReply(REPLY_PROMPT), AiGenerationFailure.NOT_SENT);
        }
    }

    @Nested
    @DisplayName("오류 상태 코드 응답")
    class StatusResponse {

        @Test
        @DisplayName("429 응답 본문의 오류 코드로 크레딧 소진을 구분하고 상태 코드를 남긴다")
        void classifiesQuotaFromErrorBody() {
            respondWith(429, """
                    {"error":{"code":"credit_balance_exhausted","type":"insufficient_quota"}}""");

            assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                    .isInstanceOfSatisfying(AiGenerationException.class, exception -> {
                        assertThat(exception.getFailure()).isEqualTo(AiGenerationFailure.QUOTA_EXCEEDED);
                        assertThat(exception.getProviderStatus()).isEqualTo(429);
                    });
        }

        @Test
        @DisplayName("요청을 거부한 400 응답은 오류 코드와 문제가 된 항목으로 원인을 남긴다")
        void keepsRejectionCause() {
            respondWith(400, """
                    {"error":{"code":"unsupported_parameter","type":"invalid_request_error","param":"reasoning.effort"}}""");

            assertThat(rejectionOfFailure()).isEqualTo(new AiRequestRejection(
                    AiRequestRejection.Cause.CONFIGURATION, "unsupported_parameter", "reasoning.effort"));
        }

        @Test
        @DisplayName("모델이 없다는 404 응답은 문제가 된 항목이 null이어도 설정 문제로 남긴다")
        void missingModelIsConfiguration() {
            respondWith(404, """
                    {"error":{"code":"model_not_found","type":"invalid_request_error","param":null}}""");

            assertThat(rejectionOfFailure()).isEqualTo(new AiRequestRejection(
                    AiRequestRejection.Cause.CONFIGURATION, "model_not_found", ""));
        }

        @Test
        @DisplayName("200 응답이 막힌 요청으로 실패해도 서버 장애가 아니라 막힌 요청으로 남긴다")
        void failedResponseWithBlockedPrompt() {
            respondWith(200, """
                    {"status":"failed","error":{"code":"invalid_prompt"},"output":[]}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.BLOCKED_PROMPT);
            assertThat(rejectionOfFailure().cause()).isEqualTo(AiRequestRejection.Cause.POLICY_OR_INPUT);
        }

        @Test
        @DisplayName("요청을 거부한 응답이 아니면 거부 원인을 남기지 않는다")
        void hasNoRejectionForOtherFailure() {
            respondWith(503, "{}");

            assertThat(rejectionOfFailure()).isNull();
        }

        private AiRequestRejection rejectionOfFailure() {
            return catchThrowableOfType(AiGenerationException.class, () -> client().generateReply(REPLY_PROMPT))
                    .getRejection();
        }

        @Test
        @DisplayName("오류 본문이 없는 429는 요청 한도 초과로 구분한다")
        void classifiesRateLimitWithoutBody() {
            respondWith(429, null);

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.RATE_LIMITED);
        }

        @Test
        @DisplayName("retry-after-ms가 있으면 Retry-After보다 먼저 대기 시간으로 쓴다")
        void prefersRetryAfterMilliseconds() {
            headers = Map.of("retry-after-ms", "1500", "Retry-After", "7");
            respondWith(429, "{}");

            assertThat(retryAfterOfFailure()).isEqualTo(Duration.ofMillis(1_500));
        }

        @Test
        @DisplayName("Retry-After의 초 값을 대기 시간으로 쓴다")
        void readsRetryAfterSeconds() {
            headers = Map.of("Retry-After", "7");
            respondWith(503, "{}");

            assertThat(retryAfterOfFailure()).isEqualTo(Duration.ofSeconds(7));
        }

        @Test
        @DisplayName("Retry-After가 HTTP 날짜면 지금부터 그 시각까지를 대기 시간으로 쓴다")
        void readsRetryAfterDate() {
            ZonedDateTime retryAt = ZonedDateTime.now(ZoneOffset.UTC).plusMinutes(2);
            headers = Map.of("Retry-After", DateTimeFormatter.RFC_1123_DATE_TIME.format(retryAt));
            respondWith(503, "{}");

            assertThat(retryAfterOfFailure()).isBetween(Duration.ofSeconds(100), Duration.ofSeconds(120));
        }

        @Test
        @DisplayName("대기 시간 헤더가 없거나 읽을 수 없으면 비워 둔다")
        void ignoresMissingOrMalformedRetryAfter() {
            headers = Map.of("Retry-After", "soon");
            respondWith(503, "{}");

            assertThat(retryAfterOfFailure()).isNull();
        }

        private Duration retryAfterOfFailure() {
            try {
                client().generateReply(REPLY_PROMPT);
            } catch (AiGenerationException exception) {
                return exception.getRetryAfter();
            }
            throw new AssertionError("AI 생성 실패가 발생해야 합니다.");
        }
    }

    @Nested
    @DisplayName("쓸 수 없는 성공 응답")
    class UnusableResponse {

        @Test
        @DisplayName("모델이 거절하면 재시도해도 해결되지 않는 거절로 구분한다")
        void refusalIsRefused() {
            respondWith(200, completed("""
                    {"type":"refusal","refusal":"답할 수 없습니다."}"""));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.REFUSED);
        }

        @Test
        @DisplayName("안전 필터로 응답이 중단되면 거절로 구분한다")
        void contentFilterIsRefused() {
            respondWith(200, """
                    {"status":"incomplete","incomplete_details":{"reason":"content_filter"},"output":[]}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.REFUSED);
        }

        @Test
        @DisplayName("출력 한도로 응답이 중단되면 받은 출력을 담아 모델 출력 문제로 구분한다")
        void outputLimitIsUnusableOutput() {
            respondWith(200, """
                    {"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},
                     "output":[{"type":"message","content":[{"type":"output_text","text":"잘린 답"}]}]}""");

            assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                    .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(List.of(
                            exception.getFailure(), exception.getOutput()))
                            .containsExactly(AiGenerationFailure.UNUSABLE_OUTPUT, "잘린 답"));
        }

        @Test
        @DisplayName("답변이 비어 있으면 모델 출력 문제로 구분한다")
        void emptyReplyIsUnusableOutput() {
            respondWith(200, completed("""
                    {"type":"output_text","text":"  "}"""));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.UNUSABLE_OUTPUT);
        }

        @Test
        @DisplayName("자동 댓글 응답이 JSON이 아니면 모델 출력 문제로 구분한다")
        void malformedAutoCommentIsUnusableOutput() {
            respondWith(200, completed("""
                    {"type":"output_text","text":"문장 1번에 댓글"}"""));

            assertFailure(() -> client().generateAutoComment(AUTO_COMMENT_PROMPT),
                    AiGenerationFailure.UNUSABLE_OUTPUT);
        }

        @Test
        @DisplayName("알 수 없는 상태로 응답하면 제공자 쪽 응답 문제로 구분한다")
        void unknownStatusIsInvalidResponse() {
            respondWith(200, """
                    {"status":"queued","output":[]}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.INVALID_RESPONSE);
        }
    }

    @Nested
    @DisplayName("회복 확인 요청")
    class Probe {

        @Test
        @DisplayName("짧은 출력 상한에 걸려 중단돼도 생성 경로가 동작하면 회복으로 본다")
        void incompleteProbeIsRecovered() {
            respondWith(200, """
                    {"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"output":[]}""");

            client().probe();

            assertThat(receivedBody).contains("\"max_output_tokens\":16");
        }

        @Test
        @DisplayName("생성에 실패하면 회복되지 않은 것으로 본다")
        void failedProbeIsProviderError() {
            respondWith(200, """
                    {"status":"failed","output":[]}""");

            assertFailure(() -> client().probe(), AiGenerationFailure.PROVIDER_ERROR);
        }
    }

    @Nested
    @DisplayName("관리자 별도 경로 생성")
    class AdminPath {

        private final JsonMapper jsonMapper = JsonMapper.builder().build();

        @Test
        @DisplayName("관리자에게 주는 답변 요청 본문은 워커가 보내는 본문과 같다")
        void replyRequestMatchesWorkerRequest() {
            respondWith(200, completed("""
                    {"type":"output_text","text":"답변"}"""));

            client().generateReply(REPLY_PROMPT);

            assertThat(jsonMapper.readTree(receivedBody))
                    .isEqualTo(jsonMapper.valueToTree(client().replyRequest(REPLY_PROMPT)));
        }

        @Test
        @DisplayName("관리자에게 주는 자동 댓글 요청 본문은 응답 형식까지 워커가 보내는 본문과 같다")
        void autoCommentRequestMatchesWorkerRequest() {
            respondWith(200, completed("""
                    {"type":"output_text","text":"{\\"sentenceNumber\\":1,\\"content\\":\\"댓글\\"}"}"""));

            client().generateAutoComment(AUTO_COMMENT_PROMPT);

            assertThat(jsonMapper.readTree(receivedBody))
                    .isEqualTo(jsonMapper.valueToTree(client().autoCommentRequest(AUTO_COMMENT_PROMPT)));
            assertThat(receivedBody).contains("\"sentenceNumber\"");
        }

    }

    @Test
    @DisplayName("API 키가 없으면 호출하지 않고 설정 오류로 구분한다")
    void missingApiKeyIsUnauthorized() {
        var unconfigured = new OpenAiCommentClient("", "model", baseUrl(), READ_TIMEOUT);

        assertFailure(() -> unconfigured.generateReply(REPLY_PROMPT), AiGenerationFailure.UNAUTHORIZED);
    }

    private OpenAiCommentClient client() {
        return new OpenAiCommentClient("test-key", "model", baseUrl(), READ_TIMEOUT);
    }

    private String baseUrl() {
        return "http://localhost:" + provider.getAddress().getPort();
    }

    private void respondWith(int status, String body) {
        this.status = status;
        this.body = body;
    }

    private String completed(String content) {
        return """
                {"status":"completed","output":[{"type":"message","content":[%s]}]}""".formatted(content);
    }

    private void assertFailure(ThrowingCallable call, AiGenerationFailure expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(expected));
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            receivedBody = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            if (delayed && !awaitRelease()) {
                return;
            }
            if (body == null) {
                exchange.sendResponseHeaders(status, -1);
                return;
            }
            headers.forEach(exchange.getResponseHeaders()::set);
            byte[] response = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, response.length);
            exchange.getResponseBody().write(response);
        }
    }

    private boolean awaitRelease() {
        try {
            return releaseResponse.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
