package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
        @DisplayName("오류 본문이 없는 429는 요청 한도 초과로 구분한다")
        void classifiesRateLimitWithoutBody() {
            respondWith(429, null);

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.RATE_LIMITED);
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
        @DisplayName("출력 한도로 응답이 중단되면 쓸 수 없는 응답으로 구분한다")
        void outputLimitIsInvalidResponse() {
            respondWith(200, """
                    {"status":"incomplete","incomplete_details":{"reason":"max_output_tokens"},"output":[]}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.INVALID_RESPONSE);
        }

        @Test
        @DisplayName("답변이 비어 있으면 쓸 수 없는 응답으로 구분한다")
        void emptyReplyIsInvalidResponse() {
            respondWith(200, completed("""
                    {"type":"output_text","text":"  "}"""));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.INVALID_RESPONSE);
        }

        @Test
        @DisplayName("자동 댓글 응답이 JSON이 아니면 쓸 수 없는 응답으로 구분한다")
        void malformedAutoCommentIsInvalidResponse() {
            respondWith(200, completed("""
                    {"type":"output_text","text":"문장 1번에 댓글"}"""));

            assertFailure(() -> client().generateAutoComment(AUTO_COMMENT_PROMPT),
                    AiGenerationFailure.INVALID_RESPONSE);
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
            exchange.getRequestBody().readAllBytes();
            if (delayed && !awaitRelease()) {
                return;
            }
            if (body == null) {
                exchange.sendResponseHeaders(status, -1);
                return;
            }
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
