package yeobaek.backend.ai.service;

import static yeobaek.backend.ai.service.AiGenerationFailure.INVALID_REQUEST;
import static yeobaek.backend.ai.service.AiGenerationFailure.INVALID_RESPONSE;
import static yeobaek.backend.ai.service.AiGenerationFailure.PROVIDER_ERROR;
import static yeobaek.backend.ai.service.AiGenerationFailure.QUOTA_EXCEEDED;
import static yeobaek.backend.ai.service.AiGenerationFailure.RATE_LIMITED;
import static yeobaek.backend.ai.service.AiGenerationFailure.REFUSED;
import static yeobaek.backend.ai.service.AiGenerationFailure.UNAUTHORIZED;
import static yeobaek.backend.ai.service.AiGenerationFailure.UNUSABLE_OUTPUT;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.databind.JsonNode;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.comment.domain.vo.CommentContent;

@Component
class GeminiCommentClient implements AiCommentGenerator {

    private static final String STOP = "STOP";
    private static final String MAX_TOKENS = "MAX_TOKENS";
    private static final String RECITATION = "RECITATION";
    private static final Set<String> BLOCKED_REASONS = Set.of(
            "SAFETY", "PROHIBITED_CONTENT", "BLOCKLIST", "SPII", "IMAGE_SAFETY");
    private static final String API_KEY_INVALID = "API_KEY_INVALID";
    private static final String FAILED_PRECONDITION = "FAILED_PRECONDITION";
    private static final int UNAUTHORIZED_STATUS = 401;
    private static final int PAYMENT_REQUIRED_STATUS = 402;
    private static final int FORBIDDEN_STATUS = 403;
    private static final int TOO_MANY_REQUESTS_STATUS = 429;
    private static final int SERVER_ERROR_STATUS = 500;
    private static final int REPLY_MAX_OUTPUT_TOKENS = 800;
    private static final int AUTO_COMMENT_MAX_OUTPUT_TOKENS = 500;
    private static final int PROBE_MAX_OUTPUT_TOKENS = 16;

    private final RestClient client;
    private final String apiKey;
    private final String modelName;

    @Autowired
    GeminiCommentClient(@Value("${yeobaek.ai.gemini-api-key:${GEMINI_API_KEY:}}") String apiKey,
                        @Value("${yeobaek.ai.gemini-model:${GEMINI_MODEL:gemini-3.5-flash-lite}}") String model,
                        @Value("${yeobaek.ai.gemini-base-url:https://generativelanguage.googleapis.com}")
                        String baseUrl) {
        this(apiKey, model, baseUrl, AiHttp.READ_TIMEOUT);
    }

    GeminiCommentClient(String apiKey, String model, String baseUrl, Duration readTimeout) {
        this.apiKey = apiKey;
        this.modelName = model;
        this.client = AiHttp.client(baseUrl, readTimeout);
    }

    @Override
    public AiProvider provider() {
        return AiProvider.GEMINI;
    }

    @Override
    public String model() {
        return modelName;
    }

    @Override
    public boolean isConfigured() {
        return !apiKey.isBlank();
    }

    @Override
    public CommentContent generateReply(AiReplyPrompt prompt) {
        return AiCommentOutputs.reply(text(send(requestBody(prompt.instructions(), prompt.inputText(),
                Map.of("maxOutputTokens", REPLY_MAX_OUTPUT_TOKENS)))));
    }

    @Override
    public AiAutoCommentDraft generateAutoComment(AiAutoCommentPrompt prompt) {
        Map<String, Object> config = Map.of(
                "maxOutputTokens", AUTO_COMMENT_MAX_OUTPUT_TOKENS,
                "responseMimeType", "application/json",
                "responseJsonSchema", AiAutoCommentPrompt.JSON_SCHEMA);
        return AiCommentOutputs.draft(text(send(requestBody(prompt.instructions(), prompt.inputText(), config))));
    }

    @Override
    public void probe() {
        JsonNode response = send(requestBody(AiProbe.INSTRUCTIONS, AiProbe.INPUT,
                Map.of("maxOutputTokens", PROBE_MAX_OUTPUT_TOKENS)));
        String finishReason = finishReason(response);
        if (!STOP.equals(finishReason) && !MAX_TOKENS.equals(finishReason)) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답이 완료되지 않았습니다: " + finishReason);
        }
    }

    Map<String, Object> requestBody(String system, String input, Map<String, Object> generationConfig) {
        Map<String, Object> body = new HashMap<>();
        body.put("systemInstruction", Map.of("parts", List.of(Map.of("text", system))));
        body.put("contents", List.of(Map.of("role", "user", "parts", List.of(Map.of("text", input)))));
        body.put("generationConfig", generationConfig);
        return body;
    }

    private String text(JsonNode response) {
        String finishReason = finishReason(response);
        if (BLOCKED_REASONS.contains(finishReason)) {
            throw new AiGenerationException(REFUSED, "AI가 응답을 거절했습니다: " + finishReason);
        }
        if (MAX_TOKENS.equals(finishReason) || RECITATION.equals(finishReason)) {
            throw new AiGenerationException(UNUSABLE_OUTPUT, "AI 응답을 쓸 수 없습니다: " + finishReason)
                    .withOutput(collectText(response));
        }
        if (!STOP.equals(finishReason)) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답이 완료되지 않았습니다: " + finishReason);
        }
        return collectText(response);
    }

    private String collectText(JsonNode response) {
        var text = new StringBuilder();
        for (JsonNode part : response.path("candidates").path(0).path("content").path("parts")) {
            if (!part.path("thought").asBoolean(false)) {
                text.append(part.path("text").asString(""));
            }
        }
        return text.toString().strip();
    }

    private String finishReason(JsonNode response) {
        if (response == null) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답 본문이 없습니다.");
        }
        String blockReason = response.path("promptFeedback").path("blockReason").asString("");
        if (!blockReason.isEmpty()) {
            throw new AiGenerationException(REFUSED, "AI가 요청을 거절했습니다: " + blockReason);
        }
        return response.path("candidates").path(0).path("finishReason").asString("");
    }

    private JsonNode send(Map<String, Object> body) {
        if (!isConfigured()) {
            throw new AiGenerationException(UNAUTHORIZED, "Gemini API 키가 설정되어 있지 않습니다.");
        }
        try {
            return client.post().uri("/v1beta/models/{model}:generateContent", modelName)
                    .headers(headers -> headers.set("x-goog-api-key", apiKey))
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            throw AiHttp.statusFailure(failureOf(exception), exception,
                    AiHttp.errorBody(exception).path("error").path("status").asString(""), "");
        } catch (RestClientException exception) {
            throw AiHttp.transportFailure(exception);
        }
    }

    AiGenerationFailure failureOf(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        if (status == TOO_MANY_REQUESTS_STATUS) {
            return RATE_LIMITED;
        }
        // 선불 잔액이 0이 되면 402로 응답한다.
        if (status == PAYMENT_REQUIRED_STATUS) {
            return QUOTA_EXCEEDED;
        }
        if (status == UNAUTHORIZED_STATUS || status == FORBIDDEN_STATUS) {
            return UNAUTHORIZED;
        }
        if (status >= SERVER_ERROR_STATUS) {
            return PROVIDER_ERROR;
        }
        JsonNode error = AiHttp.errorBody(exception).path("error");
        // 잘못된 키와 결제 미등록은 400으로 오지만 요청 문제가 아니라 계정 문제다.
        if (FAILED_PRECONDITION.equals(error.path("status").asString(""))
                || error.toString().contains(API_KEY_INVALID)) {
            return UNAUTHORIZED;
        }
        return INVALID_REQUEST;
    }
}
