package yeobaek.backend.ai.service;

import static yeobaek.backend.ai.service.AiGenerationFailure.BLOCKED_PROMPT;
import static yeobaek.backend.ai.service.AiGenerationFailure.INVALID_RESPONSE;
import static yeobaek.backend.ai.service.AiGenerationFailure.PROVIDER_ERROR;
import static yeobaek.backend.ai.service.AiGenerationFailure.REFUSED;
import static yeobaek.backend.ai.service.AiGenerationFailure.UNAUTHORIZED;
import static yeobaek.backend.ai.service.AiGenerationFailure.UNUSABLE_OUTPUT;

import java.time.Duration;
import java.util.HashMap;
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
class OpenAiCommentClient implements AiCommentGenerator {

    private static final String MESSAGE_ITEM_TYPE = "message";
    private static final String OUTPUT_TEXT_TYPE = "output_text";
    private static final String REFUSAL_TYPE = "refusal";
    private static final String CONTENT_FILTER_REASON = "content_filter";
    private static final String COMPLETED_STATUS = "completed";
    private static final String INCOMPLETE_STATUS = "incomplete";
    private static final String FAILED_STATUS = "failed";
    private static final int REPLY_MAX_OUTPUT_TOKENS = 800;
    private static final int AUTO_COMMENT_MAX_OUTPUT_TOKENS = 500;
    // Responses API가 허용하는 출력 상한의 최솟값이다.
    private static final int PROBE_MAX_OUTPUT_TOKENS = 16;
    // 지정하지 않으면 gpt-6-luna는 medium으로 추론한다.
    private static final Map<String, Object> NO_REASONING = Map.of("effort", "none");
    private static final Map<String, Object> AUTO_COMMENT_FORMAT = Map.of(
            "type", "json_schema",
            "name", "auto_comment",
            "strict", true,
            "schema", AiAutoCommentPrompt.JSON_SCHEMA);

    private final RestClient client;
    private final String apiKey;
    private final String modelName;

    @Autowired
    OpenAiCommentClient(@Value("${yeobaek.ai.openai-api-key:${OPENAI_API_KEY:}}") String apiKey,
                        @Value("${yeobaek.ai.openai-model:${OPENAI_MODEL:gpt-6-luna}}") String model,
                        @Value("${yeobaek.ai.openai-base-url:https://api.openai.com}") String baseUrl) {
        this(apiKey, model, baseUrl, AiHttp.READ_TIMEOUT);
    }

    OpenAiCommentClient(String apiKey, String model, String baseUrl, Duration readTimeout) {
        this.apiKey = apiKey;
        this.modelName = model;
        this.client = AiHttp.client(baseUrl, readTimeout);
    }

    @Override
    public AiProvider provider() {
        return AiProvider.OPENAI;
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
        return AiCommentOutputs.reply(outputText(replyRequest(prompt)));
    }

    @Override
    public AiAutoCommentDraft generateAutoComment(AiAutoCommentPrompt prompt) {
        return AiCommentOutputs.draft(outputText(autoCommentRequest(prompt)));
    }

    @Override
    public void probe() {
        Map<String, Object> body = requestBody(AiProbe.INSTRUCTIONS, AiProbe.INPUT, PROBE_MAX_OUTPUT_TOKENS);
        JsonNode response = send(body);
        if (response == null) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답 본문이 없습니다.");
        }
        // 짧은 상한에 걸려 incomplete로 끝나도 생성 경로는 동작한 것이다.
        String status = response.path("status").asString("");
        if (!COMPLETED_STATUS.equals(status) && !INCOMPLETE_STATUS.equals(status)) {
            throw new AiGenerationException(FAILED_STATUS.equals(status) ? PROVIDER_ERROR : INVALID_RESPONSE,
                    "AI 응답이 완료되지 않았습니다: " + status);
        }
    }

    Map<String, Object> replyRequest(AiReplyPrompt prompt) {
        return requestBody(prompt.instructions(), prompt.inputText(), REPLY_MAX_OUTPUT_TOKENS);
    }

    Map<String, Object> autoCommentRequest(AiAutoCommentPrompt prompt) {
        Map<String, Object> body = requestBody(
                prompt.instructions(), prompt.inputText(), AUTO_COMMENT_MAX_OUTPUT_TOKENS);
        body.put("text", Map.of("format", AUTO_COMMENT_FORMAT));
        return body;
    }

    private Map<String, Object> requestBody(String instructions, String input, int maxOutputTokens) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", modelName);
        body.put("instructions", instructions);
        body.put("input", input);
        body.put("max_output_tokens", maxOutputTokens);
        body.put("reasoning", NO_REASONING);
        body.put("store", false);
        return body;
    }

    private String outputText(Map<String, Object> body) {
        JsonNode response = send(body);
        if (response == null) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답 본문이 없습니다.");
        }
        String status = response.path("status").asString("");
        if (INCOMPLETE_STATUS.equals(status)) {
            String reason = response.path("incomplete_details").path("reason").asString("");
            if (CONTENT_FILTER_REASON.equals(reason)) {
                throw new AiGenerationException(REFUSED, "AI 응답이 완료되지 않았습니다: " + reason);
            }
            throw new AiGenerationException(UNUSABLE_OUTPUT, "AI 응답이 완료되지 않았습니다: " + reason)
                    .withOutput(replyText(response));
        }
        if (FAILED_STATUS.equals(status)) {
            if (AiRequestRejection.BLOCKED_PROMPT_CODE.equals(response.path("error").path("code").asString(""))) {
                throw new AiGenerationException(BLOCKED_PROMPT, "AI 서비스가 요청을 막았습니다.")
                        .rejectedBy(AiRequestRejection.blockedPrompt());
            }
            throw new AiGenerationException(PROVIDER_ERROR, "AI 응답 생성에 실패했습니다.");
        }
        if (!COMPLETED_STATUS.equals(status)) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답이 완료되지 않았습니다: " + status);
        }

        return replyText(response);
    }

    private JsonNode send(Map<String, Object> body) {
        if (!isConfigured()) {
            throw new AiGenerationException(UNAUTHORIZED, "OpenAI API 키가 설정되어 있지 않습니다.");
        }
        try {
            return client.post().uri("/v1/responses")
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            JsonNode error = AiHttp.errorBody(exception).path("error");
            String code = error.path("code").asString("");
            throw AiHttp.statusFailure(AiGenerationFailure.fromStatus(exception.getStatusCode().value(),
                    code, error.path("type").asString("")), exception, code, error.path("param").asString(""));
        } catch (RestClientException exception) {
            throw AiHttp.transportFailure(exception);
        }
    }

    private String replyText(JsonNode response) {
        var reply = new StringBuilder();
        for (JsonNode item : response.path("output")) {
            if (MESSAGE_ITEM_TYPE.equals(item.path("type").asString(""))) {
                appendText(item.path("content"), reply);
            }
        }
        return reply.toString().strip();
    }

    private void appendText(JsonNode content, StringBuilder reply) {
        for (JsonNode part : content) {
            String type = part.path("type").asString("");
            if (REFUSAL_TYPE.equals(type)) {
                throw new AiGenerationException(REFUSED, "AI가 응답을 거절했습니다.");
            }
            if (OUTPUT_TEXT_TYPE.equals(type)) {
                reply.append(part.path("text").asString(""));
            }
        }
    }
}
