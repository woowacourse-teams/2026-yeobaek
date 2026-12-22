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
class AnthropicCommentClient implements AiCommentGenerator {

    private static final String API_VERSION = "2026-10-21";
    private static final String END_TURN = "end_turn";
    private static final String MAX_TOKENS = "max_tokens";
    private static final String REFUSAL = "refusal";
    private static final String TEXT_TYPE = "text";
    private static final String SPEND_LIMIT_CODE = "enforced_spend_limit_reached";
    private static final int UNAUTHORIZED_STATUS = 401;
    private static final int PAYMENT_REQUIRED_STATUS = 402;
    private static final int FORBIDDEN_STATUS = 403;
    private static final int TOO_MANY_REQUESTS_STATUS = 429;
    private static final int SERVER_ERROR_STATUS = 500;
    private static final int REPLY_MAX_TOKENS = 800;
    private static final int AUTO_COMMENT_MAX_TOKENS = 500;
    private static final int PROBE_MAX_TOKENS = 16;
    // 사고 토큰도 출력 상한을 쓰므로, 켜 두면 답변이 상한에 잘린다.
    private static final Map<String, Object> THINKING_DISABLED = Map.of("type", "disabled");

    private final RestClient client;
    private final String apiKey;
    private final String modelName;

    @Autowired
    AnthropicCommentClient(@Value("${yeobaek.ai.anthropic-api-key:${ANTHROPIC_API_KEY:}}") String apiKey,
                           @Value("${yeobaek.ai.anthropic-model:${ANTHROPIC_MODEL:claude-haiku-5-5}}") String model,
                           @Value("${yeobaek.ai.anthropic-base-url:https://api.anthropic.com}") String baseUrl) {
        this(apiKey, model, baseUrl, AiHttp.READ_TIMEOUT);
    }

    AnthropicCommentClient(String apiKey, String model, String baseUrl, Duration readTimeout) {
        this.apiKey = apiKey;
        this.modelName = model;
        this.client = AiHttp.client(baseUrl, readTimeout);
    }

    @Override
    public AiProvider provider() {
        return AiProvider.ANTHROPIC;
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
                REPLY_MAX_TOKENS))));
    }

    @Override
    public AiAutoCommentDraft generateAutoComment(AiAutoCommentPrompt prompt) {
        Map<String, Object> body = requestBody(prompt.instructions(), prompt.inputText(), AUTO_COMMENT_MAX_TOKENS);
        body.put("output_config", Map.of("format",
                Map.of("type", "json_schema", "schema", AiAutoCommentPrompt.JSON_SCHEMA)));
        return AiCommentOutputs.draft(text(send(body)));
    }

    @Override
    public void probe() {
        JsonNode response = send(requestBody(AiProbe.INSTRUCTIONS, AiProbe.INPUT, PROBE_MAX_TOKENS));
        String stopReason = stopReason(response);
        if (!END_TURN.equals(stopReason) && !MAX_TOKENS.equals(stopReason)) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답이 완료되지 않았습니다: " + stopReason);
        }
    }

    Map<String, Object> requestBody(String system, String input, int maxTokens) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", modelName);
        body.put("max_tokens", maxTokens);
        body.put("system", system);
        body.put("messages", List.of(Map.of("role", "user", "content", input)));
        body.put("thinking", THINKING_DISABLED);
        return body;
    }

    private String text(JsonNode response) {
        String stopReason = stopReason(response);
        if (REFUSAL.equals(stopReason)) {
            throw new AiGenerationException(REFUSED, "AI가 응답을 거절했습니다.");
        }
        if (MAX_TOKENS.equals(stopReason)) {
            throw new AiGenerationException(UNUSABLE_OUTPUT, "AI 응답이 출력 상한에 잘렸습니다.")
                    .withOutput(collectText(response));
        }
        if (!END_TURN.equals(stopReason)) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답이 완료되지 않았습니다: " + stopReason);
        }
        return collectText(response);
    }

    private String collectText(JsonNode response) {
        var text = new StringBuilder();
        for (JsonNode block : response.path("content")) {
            if (TEXT_TYPE.equals(block.path("type").asString(""))) {
                text.append(block.path("text").asString(""));
            }
        }
        return text.toString().strip();
    }

    private String stopReason(JsonNode response) {
        if (response == null) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답 본문이 없습니다.");
        }
        return response.path("stop_reason").asString("");
    }

    private JsonNode send(Map<String, Object> body) {
        if (!isConfigured()) {
            throw new AiGenerationException(UNAUTHORIZED, "Anthropic API 키가 설정되어 있지 않습니다.");
        }
        try {
            return client.post().uri("/v1/messages")
                    .headers(headers -> {
                        headers.set("x-api-key", apiKey);
                        headers.set("anthropic-version", API_VERSION);
                    })
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            throw AiHttp.statusFailure(failureOf(exception), exception,
                    AiHttp.errorBody(exception).path("error").path("type").asString(""), "");
        } catch (RestClientException exception) {
            throw AiHttp.transportFailure(exception);
        }
    }

    AiGenerationFailure failureOf(RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        if (status == TOO_MANY_REQUESTS_STATUS) {
            String code = AiHttp.errorBody(exception).path("error").path("details").path("error_code").asString("");
            return SPEND_LIMIT_CODE.equals(code) ? QUOTA_EXCEEDED : RATE_LIMITED;
        }
        if (status == PAYMENT_REQUIRED_STATUS) {
            return QUOTA_EXCEEDED;
        }
        if (status == UNAUTHORIZED_STATUS || status == FORBIDDEN_STATUS) {
            return UNAUTHORIZED;
        }
        if (status >= SERVER_ERROR_STATUS) {
            return PROVIDER_ERROR;
        }
        return INVALID_REQUEST;
    }
}
