package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import yeobaek.backend.comment.domain.vo.CommentContent;

class AnthropicCommentClientTest {

    private static final AiReplyPrompt REPLY_PROMPT = new AiReplyPrompt(
            "지침", "책", List.of("저자"), "문장", List.of("문단"), "질문");
    private static final AiAutoCommentPrompt AUTO_COMMENT_PROMPT = new AiAutoCommentPrompt(
            "지침", "책", List.of("저자"), null, List.of(List.of("문장")));

    private final FakeAiServer server = new FakeAiServer();
    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @AfterEach
    void stopServer() {
        server.close();
    }

    @Test
    @DisplayName("Messages API로 지시문과 입력을 보내고 사고를 끈 채 출력 상한을 둔다")
    void sendsMessagesRequest() {
        server.respondWith(200, message("end_turn", "함께 생각해 봅시다."));

        assertThat(client().generateReply(REPLY_PROMPT)).isEqualTo(new CommentContent("함께 생각해 봅시다."));

        JsonNode request = jsonMapper.readTree(server.receivedBody());
        assertThat(List.of(server.receivedPath(), server.receivedHeader("x-api-key"),
                server.receivedHeader("anthropic-version")))
                .containsExactly("/v1/messages", "test-key", "2026-10-21");
        assertThat(request.path("system").asString()).isEqualTo(REPLY_PROMPT.instructions());
        assertThat(request.path("max_tokens").asInt()).isEqualTo(800);
        assertThat(request.path("thinking").path("type").asString()).isEqualTo("disabled");
    }

    @Test
    @DisplayName("자동 댓글은 JSON 스키마로 출력 형식을 정해 받는다")
    void requestsStructuredAutoComment() {
        server.respondWith(200, message("end_turn", "{\\\"sentenceNumber\\\":1,\\\"content\\\":\\\"댓글\\\"}"));

        assertThat(client().generateAutoComment(AUTO_COMMENT_PROMPT)).isEqualTo(new AiAutoCommentDraft(1, "댓글"));

        JsonNode format = jsonMapper.readTree(server.receivedBody()).path("output_config").path("format");
        assertThat(format.path("type").asString()).isEqualTo("json_schema");
        assertThat(format.path("schema").path("required").toString()).contains("sentenceNumber", "content");
    }

    @Nested
    @DisplayName("쓸 수 없는 성공 응답")
    class UnusableResponse {

        @Test
        @DisplayName("거절로 멈추면 다른 서비스에 다시 묻지 않는 거절로 구분한다")
        void refusalIsRefused() {
            server.respondWith(200, """
                    {"stop_reason":"refusal","content":[]}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.REFUSED);
        }

        @Test
        @DisplayName("출력 상한에 잘리면 모델 출력 문제로 구분한다")
        void maxTokensIsUnusableOutput() {
            server.respondWith(200, message("max_tokens", "잘린 답"));

            assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                    .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(List.of(
                            exception.getFailure(), exception.getOutput()))
                            .containsExactly(AiGenerationFailure.UNUSABLE_OUTPUT, "잘린 답"));
        }

        @Test
        @DisplayName("알 수 없는 이유로 멈추면 제공자 쪽 응답 문제로 구분한다")
        void unknownStopReasonIsInvalidResponse() {
            server.respondWith(200, message("pause_turn", "중간"));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.INVALID_RESPONSE);
        }
    }

    @Nested
    @DisplayName("오류 상태 코드 응답")
    class StatusResponse {

        @ParameterizedTest(name = "{0} {1} → {2}")
        @CsvSource({
                "429, rate_limit_error, RATE_LIMITED",
                "402, billing_error, QUOTA_EXCEEDED",
                "401, authentication_error, UNAUTHORIZED",
                "403, permission_error, UNAUTHORIZED",
                "500, api_error, PROVIDER_ERROR",
                "529, overloaded_error, PROVIDER_ERROR",
                "400, invalid_request_error, INVALID_REQUEST"
        })
        @DisplayName("상태 코드로 서비스 장애, 계정 문제, 요청 문제를 구분한다")
        void classifiesByStatus(int status, String type, AiGenerationFailure expected) {
            server.respondWith(status, """
                    {"type":"error","error":{"type":"%s","message":"오류"}}""".formatted(type));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), expected);
        }

        @Test
        @DisplayName("지출 상한에 닿은 429는 일시적 한도가 아니라 한도 소진으로 구분한다")
        void spendLimitIsQuotaExceeded() {
            server.respondWith(429, """
                    {"type":"error","error":{"type":"rate_limit_error",
                    "details":{"error_code":"enforced_spend_limit_reached"}}}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.QUOTA_EXCEEDED);
        }

        @Test
        @DisplayName("응답이 알려 준 대기 시간을 다음 시도에 쓴다")
        void readsRetryAfter() {
            server.respondWith(429, "{}", Map.of("retry-after", "12"));

            assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                    .isInstanceOfSatisfying(AiGenerationException.class,
                            exception -> assertThat(exception.getRetryAfter()).isEqualTo(Duration.ofSeconds(12)));
        }
    }

    @Test
    @DisplayName("최소 생성 요청은 출력 상한에 잘려도 생성 경로가 동작하면 회복으로 본다")
    void probeAcceptsMaxTokens() {
        server.respondWith(200, message("max_tokens", "o"));

        client().probe();

        assertThat(jsonMapper.readTree(server.receivedBody()).path("max_tokens").asInt()).isEqualTo(16);
    }

    @Test
    @DisplayName("API 키가 없으면 설정하지 않은 서비스로 보고 호출하지 않는다")
    void missingApiKeyIsNotConfigured() {
        var unconfigured = new AnthropicCommentClient("", "model", server.baseUrl(), Duration.ofSeconds(1));

        assertThat(unconfigured.isConfigured()).isFalse();
        assertFailure(() -> unconfigured.generateReply(REPLY_PROMPT), AiGenerationFailure.UNAUTHORIZED);
        assertThat(server.receivedBody()).isNull();
    }

    @Test
    @DisplayName("원인을 알 수 없는 400은 추정하지 않고 오류 식별자만 남긴다")
    void keepsUnknownRejection() {
        server.respondWith(400, """
                {"type":"error","error":{"type":"invalid_request_error","message":"오류"}}""");

        assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(exception.getRejection())
                        .isEqualTo(new AiRequestRejection(AiRequestRejection.Cause.UNKNOWN, "invalid_request_error", "")));
    }

    private AnthropicCommentClient client() {
        return new AnthropicCommentClient("test-key", "claude-haiku-5-5", server.baseUrl(), Duration.ofSeconds(1));
    }

    private String message(String stopReason, String text) {
        return """
                {"stop_reason":"%s","content":[{"type":"text","text":"%s"}]}""".formatted(stopReason, text);
    }

    private void assertFailure(ThrowingCallable call, AiGenerationFailure expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(expected));
    }
}
