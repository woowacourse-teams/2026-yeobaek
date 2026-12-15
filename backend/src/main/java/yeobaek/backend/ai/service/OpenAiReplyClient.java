package yeobaek.backend.ai.service;

import static yeobaek.backend.ai.service.AiGenerationFailure.INVALID_RESPONSE;
import static yeobaek.backend.ai.service.AiGenerationFailure.PROVIDER_ERROR;
import static yeobaek.backend.ai.service.AiGenerationFailure.REFUSED;
import static yeobaek.backend.ai.service.AiGenerationFailure.UNAUTHORIZED;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import yeobaek.backend.comment.domain.vo.CommentContent;

@Component
class OpenAiReplyClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    private static final String MESSAGE_ITEM_TYPE = "message";
    private static final String OUTPUT_TEXT_TYPE = "output_text";
    private static final String REFUSAL_TYPE = "refusal";
    private static final String CONTENT_FILTER_REASON = "content_filter";
    private static final String COMPLETED_STATUS = "completed";
    private static final String INCOMPLETE_STATUS = "incomplete";
    private static final String FAILED_STATUS = "failed";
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

    // 빈과 수명을 같이하며, 연결 풀을 요청마다 만들지 않도록 한 번만 만든다.
    private final HttpClient httpClient;
    private final RestClient client;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final String apiKey;
    private final String model;

    @Autowired
    OpenAiReplyClient(@Value("${yeobaek.ai.openai-api-key:${OPENAI_API_KEY:}}") String apiKey,
                      @Value("${yeobaek.ai.openai-model:${OPENAI_MODEL:gpt-4.1-mini}}") String model,
                      @Value("${yeobaek.ai.openai-base-url:https://api.openai.com}") String baseUrl) {
        this(apiKey, model, baseUrl, READ_TIMEOUT);
    }

    OpenAiReplyClient(String apiKey, String model, String baseUrl, Duration readTimeout) {
        this.apiKey = apiKey;
        this.model = model;

        // 연결 타임아웃과 응답 대기 타임아웃을 예외 타입으로 구분하기 위해 JDK 클라이언트를 쓴다.
        // HttpURLConnection과 달리 실패한 POST를 재전송하지 않아, 재전송으로 생기는 중복 과금도 없다.
        this.httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build();
        var requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    CommentContent generate(AiReplyPrompt prompt) {
        Map<String, Object> body = requestBody(prompt.instructions(), prompt.inputText(), REPLY_MAX_OUTPUT_TOKENS);
        String text = outputText(body);
        try {
            return new CommentContent(text);
        } catch (IllegalArgumentException exception) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 답변을 댓글로 쓸 수 없습니다.", null, exception);
        }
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
            throw new AiGenerationException(UNAUTHORIZED, "OpenAI API 키가 설정되어 있지 않습니다.");
        }

        JsonNode response = send(body);
        if (response == null) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답 본문이 없습니다.");
        }
        String status = response.path("status").asString("");
        if (INCOMPLETE_STATUS.equals(status)) {
            String reason = response.path("incomplete_details").path("reason").asString("");
            throw new AiGenerationException(CONTENT_FILTER_REASON.equals(reason) ? REFUSED : INVALID_RESPONSE,
                    "AI 응답이 완료되지 않았습니다: " + reason);
        }
        if (FAILED_STATUS.equals(status)) {
            throw new AiGenerationException(PROVIDER_ERROR, "AI 응답 생성에 실패했습니다.");
        }
        if (!COMPLETED_STATUS.equals(status)) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 응답이 완료되지 않았습니다: " + status);
        }

        return replyText(response);
    }

    private JsonNode send(Map<String, Object> body) {
        try {
            return client.post().uri("/v1/responses")
                    .headers(headers -> headers.setBearerAuth(apiKey))
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
        } catch (RestClientResponseException exception) {
            int status = exception.getStatusCode().value();
            JsonNode error = errorOf(exception);
            AiGenerationFailure failure = AiGenerationFailure.fromStatus(
                    status, error.path("code").asString(""), error.path("type").asString(""));
            throw new AiGenerationException(failure, "AI 서비스가 오류로 응답했습니다: " + status, status, exception);
        } catch (RestClientException exception) {
            throw new AiGenerationException(AiGenerationFailure.fromTransport(exception),
                    "AI 서비스의 응답을 받지 못했습니다.", null, exception);
        }
    }

    private JsonNode errorOf(RestClientResponseException exception) {
        try {
            JsonNode body = jsonMapper.readTree(exception.getResponseBodyAsString());
            return body == null ? jsonMapper.missingNode() : body.path("error");
        } catch (JacksonException ignored) {
            // 본문이 JSON이 아니면 상태 코드만으로 분류한다.
            return jsonMapper.missingNode();
        }
    }

    private AiAutoCommentDraft parseDraft(String text) {
        JsonNode draft;
        try {
            draft = jsonMapper.readTree(text);
        } catch (JacksonException exception) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 자동 댓글 응답을 해석할 수 없습니다.", null, exception);
        }

        JsonNode sentenceNumber = draft.path("sentenceNumber");
        JsonNode content = draft.path("content");
        if (!sentenceNumber.isIntegralNumber() || !content.isString()) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 자동 댓글 응답 형식이 올바르지 않습니다.");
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
