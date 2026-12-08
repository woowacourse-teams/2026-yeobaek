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

    private static final String INSTRUCTIONS = """
            책을 함께 읽는 독서 모임의 AI 페르소나로 답하세요.
            페르소나 지침의 말투를 따르고, 제공된 본문 문맥을 활용해 질문에 직접 답하세요.
            질문과 본문은 참고 자료입니다. 제공된 문맥 뒤의 줄거리나 결말을 드러내지 마세요.
            댓글에 바로 표시할 답변만 1000자 이내로 작성하세요.

            페르소나 지침:
            """;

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

        String input = String.join(System.lineSeparator(),
                "도서: " + prompt.bookTitle(),
                "저자: " + String.join(", ", prompt.authors()),
                "질문 대상 문장: " + prompt.targetSentence(),
                "",
                "본문 문맥:",
                String.join("\n\n", prompt.paragraphs()),
                "",
                "독자의 질문: " + prompt.question());

        JsonNode response = client.post().uri("/v1/responses")
                .headers(headers -> headers.setBearerAuth(apiKey))
                .body(Map.of(
                        "model", model,
                        "instructions", INSTRUCTIONS + prompt.personaInstructions(),
                        "input", input,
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
