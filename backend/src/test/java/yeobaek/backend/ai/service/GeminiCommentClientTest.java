package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import yeobaek.backend.comment.domain.vo.CommentContent;

class GeminiCommentClientTest {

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
    @DisplayName("generateContent로 지시문과 입력을 보내고 사고 부분은 답변에서 뺀다")
    void sendsGenerateContentRequest() {
        server.respondWith(200, """
                {"candidates":[{"finishReason":"STOP","content":{"parts":[
                {"text":"생각 중","thought":true},{"text":"함께 생각해 봅시다."}]}}]}""");

        assertThat(client().generateReply(REPLY_PROMPT)).isEqualTo(new CommentContent("함께 생각해 봅시다."));

        JsonNode request = jsonMapper.readTree(server.receivedBody());
        assertThat(List.of(server.receivedPath(), server.receivedHeader("x-goog-api-key")))
                .containsExactly("/v1beta/models/gemini-3.5-flash-lite:generateContent", "test-key");
        assertThat(request.path("systemInstruction").path("parts").path(0).path("text").asString())
                .isEqualTo(REPLY_PROMPT.instructions());
        assertThat(request.path("generationConfig").path("maxOutputTokens").asInt()).isEqualTo(800);
    }

    @Test
    @DisplayName("자동 댓글은 JSON 스키마로 출력 형식을 정해 받는다")
    void requestsStructuredAutoComment() {
        server.respondWith(200, candidate("STOP", "{\\\"sentenceNumber\\\":1,\\\"content\\\":\\\"댓글\\\"}"));

        assertThat(client().generateAutoComment(AUTO_COMMENT_PROMPT)).isEqualTo(new AiAutoCommentDraft(1, "댓글"));

        JsonNode config = jsonMapper.readTree(server.receivedBody()).path("generationConfig");
        assertThat(config.path("responseMimeType").asString()).isEqualTo("application/json");
        assertThat(config.path("responseJsonSchema").path("required").toString())
                .contains("sentenceNumber", "content");
    }

    @Nested
    @DisplayName("쓸 수 없는 성공 응답")
    class UnusableResponse {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII"})
        @DisplayName("안전 차단으로 멈추면 거절로 구분한다")
        void blockedFinishIsRefused(String finishReason) {
            server.respondWith(200, candidate(finishReason, ""));

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.REFUSED);
        }

        @Test
        @DisplayName("입력이 차단되면 거절로 구분한다")
        void blockedPromptIsRefused() {
            server.respondWith(200, """
                    {"promptFeedback":{"blockReason":"SAFETY"}}""");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.REFUSED);
        }

        @Test
        @DisplayName("출력 상한에 잘리면 모델 출력 문제로 구분한다")
        void maxTokensIsUnusableOutput() {
            server.respondWith(200, candidate("MAX_TOKENS", "잘린 답"));

            assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                    .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(List.of(
                            exception.getFailure(), exception.getOutput()))
                            .containsExactly(AiGenerationFailure.UNUSABLE_OUTPUT, "잘린 답"));
        }

        @Test
        @DisplayName("후보 없이 응답하면 제공자 쪽 응답 문제로 구분한다")
        void missingCandidateIsInvalidResponse() {
            server.respondWith(200, "{}");

            assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.INVALID_RESPONSE);
        }
    }

    @ParameterizedTest(name = "{0} {1} → {2}")
    @CsvSource({
            "429, RESOURCE_EXHAUSTED, RATE_LIMITED",
            "402, PAYMENT_REQUIRED, QUOTA_EXCEEDED",
            "403, PERMISSION_DENIED, UNAUTHORIZED",
            "400, FAILED_PRECONDITION, UNAUTHORIZED",
            "500, INTERNAL, PROVIDER_ERROR",
            "503, UNAVAILABLE, PROVIDER_ERROR",
            "400, INVALID_ARGUMENT, INVALID_REQUEST"
    })
    @DisplayName("상태 코드와 오류 상태로 서비스 장애, 계정 문제, 요청 문제를 구분한다")
    void classifiesByStatus(int status, String errorStatus, AiGenerationFailure expected) {
        server.respondWith(status, """
                {"error":{"code":%d,"status":"%s","message":"오류"}}""".formatted(status, errorStatus));

        assertFailure(() -> client().generateReply(REPLY_PROMPT), expected);
    }

    @Test
    @DisplayName("잘못된 API 키는 400으로 와도 계정 문제로 구분한다")
    void invalidApiKeyIsUnauthorized() {
        server.respondWith(400, """
                {"error":{"code":400,"status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}""");

        assertFailure(() -> client().generateReply(REPLY_PROMPT), AiGenerationFailure.UNAUTHORIZED);
    }

    @Test
    @DisplayName("최소 생성 요청은 출력 상한에 잘려도 생성 경로가 동작하면 회복으로 본다")
    void probeAcceptsMaxTokens() {
        server.respondWith(200, candidate("MAX_TOKENS", "o"));

        client().probe();

        assertThat(jsonMapper.readTree(server.receivedBody()).path("generationConfig").path("maxOutputTokens")
                .asInt()).isEqualTo(16);
    }

    @Test
    @DisplayName("원인을 알 수 없는 400은 추정하지 않고 오류 식별자만 남긴다")
    void keepsUnknownRejection() {
        server.respondWith(400, """
                {"error":{"code":400,"status":"INVALID_ARGUMENT","message":"오류"}}""");

        assertThatThrownBy(() -> client().generateReply(REPLY_PROMPT))
                .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(exception.getRejection())
                        .isEqualTo(new AiRequestRejection(AiRequestRejection.Cause.UNKNOWN, "INVALID_ARGUMENT", "")));
    }

    private GeminiCommentClient client() {
        return new GeminiCommentClient("test-key", "gemini-3.5-flash-lite", server.baseUrl(), Duration.ofSeconds(1));
    }

    private String candidate(String finishReason, String text) {
        return """
                {"candidates":[{"finishReason":"%s","content":{"parts":[{"text":"%s"}]}}]}"""
                .formatted(finishReason, text);
    }

    private void assertFailure(ThrowingCallable call, AiGenerationFailure expected) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(expected));
    }
}
