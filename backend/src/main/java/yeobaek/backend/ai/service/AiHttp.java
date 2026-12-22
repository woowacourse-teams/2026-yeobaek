package yeobaek.backend.ai.service;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

final class AiHttp {

    static final Duration READ_TIMEOUT = Duration.ofSeconds(30);
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(5);
    private static final String RETRY_AFTER_MS_HEADER = "retry-after-ms";
    private static final double MILLIS_PER_SECOND = 1_000;
    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private AiHttp() {
    }

    static RestClient client(String baseUrl, Duration readTimeout) {
        // 두 타임아웃을 예외 타입으로 구분하고 실패한 POST를 몰래 재전송하지 않도록 JDK 클라이언트를 쓴다.
        var requestFactory = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(CONNECT_TIMEOUT)
                .build());
        requestFactory.setReadTimeout(readTimeout);
        return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    static AiGenerationException transportFailure(RestClientException exception) {
        return new AiGenerationException(AiGenerationFailure.fromTransport(exception),
                "AI 서비스의 응답을 받지 못했습니다.", null, exception);
    }

    private static AiGenerationException statusFailure(AiGenerationFailure failure,
                                                       RestClientResponseException exception) {
        int status = exception.getStatusCode().value();
        return new AiGenerationException(failure, "AI 서비스가 오류로 응답했습니다: " + status, status,
                retryAfter(exception.getResponseHeaders()), exception);
    }

    static AiGenerationException statusFailure(AiGenerationFailure failure, RestClientResponseException exception,
                                               String errorCode, String errorParam) {
        AiGenerationException statusFailure = statusFailure(failure, exception);
        if (failure == AiGenerationFailure.INVALID_REQUEST || failure == AiGenerationFailure.BLOCKED_PROMPT) {
            statusFailure.rejectedBy(AiRequestRejection.of(
                    exception.getStatusCode().value(), errorCode, errorParam));
        }
        return statusFailure;
    }

    static JsonNode errorBody(RestClientResponseException exception) {
        try {
            JsonNode body = JSON_MAPPER.readTree(exception.getResponseBodyAsString());
            return body == null ? JSON_MAPPER.missingNode() : body;
        } catch (JacksonException ignored) {
            return JSON_MAPPER.missingNode();
        }
    }

    // retry-after-ms는 OpenAI 문서에는 없지만 공식 SDK가 Retry-After보다 먼저 읽는 헤더다.
    static Duration retryAfter(HttpHeaders headers) {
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

    static JsonMapper jsonMapper() {
        return JSON_MAPPER;
    }

    private static Duration parseSeconds(String value, double unitsPerSecond) {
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

    private static Duration positive(Duration duration) {
        return duration == null || duration.isNegative() || duration.isZero() ? null : duration;
    }
}
