package yeobaek.backend.ai.service;

import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import yeobaek.backend.comment.domain.vo.CommentContent;

@Component
class OpenAiReplyClient {

    private static final String MESSAGE_ITEM_TYPE = "message";
    private static final String OUTPUT_TEXT_TYPE = "output_text";
    private static final int REPLY_MAX_OUTPUT_TOKENS = 800;
    private static final int AUTO_COMMENT_MAX_OUTPUT_TOKENS = 500;
    private static final Map<String, Object> AUTO_COMMENT_FORMAT = Map.of(
            "type", "json_schema",
            "name", "auto_comment",
            "strict", true,
            "schema", Map.of(
                    "type", "object",
                    "properties", Map.of(
                            "sentenceNumber", Map.of("type", "integer"),
                            "content", Map.of("type", "string")),
                    "required", List.of("sentenceNumber", "content"),
                    "additionalProperties", false));

    private final RestClient client;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final String apiKey;
    private final String model;

    OpenAiReplyClient(@Value("${yeobaek.ai.openai-api-key:${OPENAI_API_KEY:}}") String apiKey,
                      @Value("${yeobaek.ai.openai-model:${OPENAI_MODEL:gpt-4.1-mini}}") String model,
                      @Value("${yeobaek.ai.openai-base-url:https://api.openai.com}") String baseUrl) {
        this.apiKey = apiKey;
        this.model = model;

        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(30));
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    CommentContent generate(AiReplyPrompt prompt) {
        Map<String, Object> body = requestBody(prompt.instructions(), prompt.inputText(), REPLY_MAX_OUTPUT_TOKENS);
        return new CommentContent(outputText(body));
    }

    AiAutoCommentDraft generateAutoComment(AiAutoCommentPrompt prompt) {
        Map<String, Object> body = requestBody(
                prompt.instructions(), prompt.inputText(), AUTO_COMMENT_MAX_OUTPUT_TOKENS);
        body.put("text", Map.of("format", AUTO_COMMENT_FORMAT));

        return parseDraft(outputText(body));
    }

    private Map<String, Object> requestBody(String instructions, String input, int maxOutputTokens) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("instructions", instructions);
        body.put("input", input);
        body.put("max_output_tokens", maxOutputTokens);
        body.put("store", false);
        return body;
    }

    private String outputText(Map<String, Object> body) {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("OpenAI API 키가 설정되어 있지 않습니다.");
        }

        JsonNode response = client.post().uri("/v1/responses")
                .headers(headers -> headers.setBearerAuth(apiKey))
                .body(body)
                .retrieve()
                .body(JsonNode.class);

        if (response == null || !"completed".equals(response.path("status").asString(""))) {
            throw new IllegalStateException("AI 응답이 완료되지 않았습니다.");
        }

        return replyText(response);
    }

    private AiAutoCommentDraft parseDraft(String text) {
        JsonNode draft;
        try {
            draft = jsonMapper.readTree(text);
        } catch (JacksonException exception) {
            throw new IllegalStateException("AI 자동 댓글 응답을 해석할 수 없습니다.", exception);
        }

        JsonNode sentenceNumber = draft.path("sentenceNumber");
        JsonNode content = draft.path("content");
        if (!sentenceNumber.isIntegralNumber() || !content.isString()) {
            throw new IllegalStateException("AI 자동 댓글 응답 형식이 올바르지 않습니다.");
        }
        return new AiAutoCommentDraft(sentenceNumber.asInt(), content.asString().strip());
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
            if (OUTPUT_TEXT_TYPE.equals(part.path("type").asString(""))) {
                reply.append(part.path("text").asString(""));
            }
        }
    }
}
