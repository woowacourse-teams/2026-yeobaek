package yeobaek.backend.ai.service;

import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import yeobaek.backend.comment.domain.vo.CommentContent;

@Component
class OpenAiReplyClient {

    private static final String MESSAGE_ITEM_TYPE = "message";
    private static final String OUTPUT_TEXT_TYPE = "output_text";

    private final RestClient client;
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
        if (apiKey.isBlank()) {
            throw new IllegalStateException("OpenAI API 키가 설정되어 있지 않습니다.");
        }

        JsonNode response = client.post().uri("/v1/responses")
                .headers(headers -> headers.setBearerAuth(apiKey))
                .body(Map.of(
                        "model", model,
                        "instructions", prompt.instructions(),
                        "input", prompt.inputText(),
                        "max_output_tokens", 800,
                        "store", false))
                .retrieve()
                .body(JsonNode.class);

        if (response == null || !"completed".equals(response.path("status").asString(""))) {
            throw new IllegalStateException("AI 응답이 완료되지 않았습니다.");
        }

        return new CommentContent(replyText(response));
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
