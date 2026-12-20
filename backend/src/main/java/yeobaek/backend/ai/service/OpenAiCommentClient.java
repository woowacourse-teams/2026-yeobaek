package yeobaek.backend.ai.service;

import static yeobaek.backend.ai.service.AiGenerationFailure.INVALID_RESPONSE;
import static yeobaek.backend.ai.service.AiGenerationFailure.PROVIDER_ERROR;
import static yeobaek.backend.ai.service.AiGenerationFailure.REFUSED;
import static yeobaek.backend.ai.service.AiGenerationFailure.UNAUTHORIZED;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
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
class OpenAiCommentClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    private static final String MESSAGE_ITEM_TYPE = "message";
    private static final String OUTPUT_TEXT_TYPE = "output_text";
    private static final String REFUSAL_TYPE = "refusal";
    private static final String CONTENT_FILTER_REASON = "content_filter";
    private static final String COMPLETED_STATUS = "completed";
    private static final String INCOMPLETE_STATUS = "incomplete";
    private static final String FAILED_STATUS = "failed";
    private static final String RETRY_AFTER_MS_HEADER = "retry-after-ms";
    private static final double MILLIS_PER_SECOND = 1_000;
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

    @Autowired
    OpenAiCommentClient(@Value("${yeobaek.ai.openai-api-key:${OPENAI_API_KEY:}}") String apiKey,
                      @Value("${yeobaek.ai.openai-model:${OPENAI_MODEL:gpt-4.1-mini}}") String model,
                      @Value("${yeobaek.ai.openai-base-url:https://api.openai.com}") String baseUrl) {
        this(apiKey, model, baseUrl, READ_TIMEOUT);
    }

    OpenAiCommentClient(String apiKey, String model, String baseUrl, Duration readTimeout) {
        this.apiKey = apiKey;
        this.model = model;

        // 두 타임아웃을 예외 타입으로 구분하고 실패한 POST를 몰래 재전송하지 않도록 JDK 클라이언트를 쓴다.
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build());
        requestFactory.setReadTimeout(readTimeout);
        this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    CommentContent generateReply(AiReplyPrompt prompt) {
        return parseReply(outputText(replyRequest(prompt)));
    }

    AiAutoCommentDraft generateAutoComment(AiAutoCommentPrompt prompt) {
        return parseDraft(outputText(autoCommentRequest(prompt)));
    }

    // 관리자가 다른 AI 서비스에 같은 요청을 보낼 수 있도록, 워커와 관리자 조회가 이 본문을 함께 쓴다.
    Map<String, Object> replyRequest(AiReplyPrompt prompt) {
        return requestBody(prompt.instructions(), prompt.inputText(), REPLY_MAX_OUTPUT_TOKENS);
    }

    Map<String, Object> autoCommentRequest(AiAutoCommentPrompt prompt) {
        Map<String, Object> body = requestBody(
                prompt.instructions(), prompt.inputText(), AUTO_COMMENT_MAX_OUTPUT_TOKENS);
        body.put("text", Map.of("format", AUTO_COMMENT_FORMAT));
        return body;
    }

    CommentContent parseReply(String text) {
        try {
            return new CommentContent(text.strip());
        } catch (IllegalArgumentException exception) {
            throw new AiGenerationException(INVALID_RESPONSE, "AI 답변을 댓글로 쓸 수 없습니다.", null, exception);
        }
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
            throw new AiGenerationException(failure, "AI 서비스가 오류로 응답했습니다: " + status, status,
                    retryAfter(exception.getResponseHeaders()), exception);
        } catch (RestClientException exception) {
            throw new AiGenerationException(AiGenerationFailure.fromTransport(exception),
                    "AI 서비스의 응답을 받지 못했습니다.", null, exception);
        }
    }

    // retry-after-ms는 OpenAI 문서에는 없지만 공식 SDK가 Retry-After보다 먼저 읽는 헤더다.
    private Duration retryAfter(HttpHeaders headers) {
        if (headers == null) {
            return null;
        }
        String millis = headers.getFirst(RETRY_AFTER_MS_HEADER);
        if (millis != null) {
            Duration parsed = positive(parseSeconds(millis.strip(), MILLIS_PER_SECOND));
            if (parsed != null) {
                return parsed;
            }
        }
        String value = headers.getFirst(HttpHeaders.RETRY_AFTER);
        if (value == null) {
            return null;
        }
        Duration seconds = parseSeconds(value.strip(), 1);
        if (seconds != null) {
            return positive(seconds);
        }
        try {
            ZonedDateTime retryAt = ZonedDateTime.parse(value.strip(), DateTimeFormatter.RFC_1123_DATE_TIME);
            return positive(Duration.between(ZonedDateTime.now(retryAt.getZone()), retryAt));
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    private Duration parseSeconds(String value, double unitsPerSecond) {
        try {
            double amount = Double.parseDouble(value);
            if (!Double.isFinite(amount)) {
                return null;
            }
            return Duration.ofMillis(Math.round(amount / unitsPerSecond * MILLIS_PER_SECOND));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private Duration positive(Duration duration) {
        return duration == null || duration.isNegative() || duration.isZero() ? null : duration;
    }

    private JsonNode errorOf(RestClientResponseException exception) {
        try {
            JsonNode body = jsonMapper.readTree(exception.getResponseBodyAsString());
            return body == null ? jsonMapper.missingNode() : body.path("error");
        } catch (JacksonException ignored) {
            return jsonMapper.missingNode();
        }
    }

    AiAutoCommentDraft parseDraft(String text) {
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
