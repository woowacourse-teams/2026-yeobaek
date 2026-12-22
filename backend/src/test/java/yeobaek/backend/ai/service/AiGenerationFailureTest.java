package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ConnectException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;

class AiGenerationFailureTest {

    @Nested
    @DisplayName("재시도 성격")
    class RetryKind {

        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
                "NOT_SENT, SAFE",
                "RATE_LIMITED, SAFE",
                "NO_RESPONSE, BILLING_RISK",
                "PROVIDER_ERROR, BILLING_RISK",
                "INVALID_RESPONSE, BILLED_AGAIN",
                "UNUSABLE_OUTPUT, BILLED_AGAIN",
                "QUOTA_EXCEEDED, SAFE",
                "UNAUTHORIZED, SAFE",
                "INVALID_REQUEST, SAFE",
                "BLOCKED_PROMPT, NONE",
                "REFUSED, NONE",
                "NO_PROVIDER, NONE",
                "UNUSABLE_OUTPUT_ON_ALL_PROVIDERS, NONE"
        })
        @DisplayName("요청이 처리됐을 가능성과 재시도로 해결될 가능성에 따라 재시도 성격을 정한다")
        void belongsToRetryKind(AiGenerationFailure failure, AiGenerationFailure.Retry expected) {
            assertThat(failure.getRetry()).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("제공자 차단 판단")
    class CircuitKind {

        /**
         * 목적: 다른 제공자로 풀릴 실패는 제공자를 바꾸고, 모델 출력이나 정책 문제로는 멀쩡한 제공자를 끊지 않는다.
         * 방법: 실패 분류마다 연속 실패로 세는지, 바로 끊는지, 세지 않는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
         */
        @ParameterizedTest(name = "{0} → {1}")
        @CsvSource({
                "NOT_SENT, COUNT",
                "RATE_LIMITED, OPEN",
                "NO_RESPONSE, COUNT",
                "PROVIDER_ERROR, COUNT",
                "INVALID_RESPONSE, COUNT",
                "UNUSABLE_OUTPUT, IGNORE",
                "QUOTA_EXCEEDED, OPEN",
                "UNAUTHORIZED, OPEN",
                "INVALID_REQUEST, OPEN",
                "BLOCKED_PROMPT, IGNORE",
                "REFUSED, IGNORE",
                "NO_PROVIDER, IGNORE",
                "UNUSABLE_OUTPUT_ON_ALL_PROVIDERS, IGNORE"
        })
        @DisplayName("제공자 쪽 장애만 세고, 계정 문제와 거부된 요청은 바로 끊으며, 모델 출력·정책 문제는 세지 않는다")
        void belongsToCircuitKind(AiGenerationFailure failure, AiGenerationFailure.Circuit expected) {
            assertThat(failure.getCircuit()).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("오류 상태 코드 응답")
    class StatusResponse {

        @ParameterizedTest(name = "{0} {1}/{2} → {3}")
        @CsvSource({
                "429, rate_limit_exceeded, requests, RATE_LIMITED",
                "429, slow_down, rate_limit_error, RATE_LIMITED",
                "429, credit_balance_exhausted, insufficient_quota, QUOTA_EXCEEDED",
                "429, project_spend_limit_exceeded, '', QUOTA_EXCEEDED",
                "429, '', insufficient_quota, QUOTA_EXCEEDED",
                "401, invalid_api_key, '', UNAUTHORIZED",
                "403, unsupported_country_region_territory, '', UNAUTHORIZED",
                "403, misalignment_policy_violation, '', REFUSED",
                "500, '', server_error, PROVIDER_ERROR",
                "503, server_is_overloaded, '', PROVIDER_ERROR",
                "504, '', '', PROVIDER_ERROR",
                "422, '', '', PROVIDER_ERROR",
                "400, '', invalid_request_error, INVALID_REQUEST",
                "400, unsupported_parameter, invalid_request_error, INVALID_REQUEST",
                "400, invalid_prompt, invalid_request_error, BLOCKED_PROMPT",
                "404, model_not_found, '', INVALID_REQUEST"
        })
        @DisplayName("상태 코드와 오류 코드로 재시도 가능성과 과금 위험이 다른 실패를 구분한다")
        void classifiesByStatusAndErrorCode(int status, String code, String type, AiGenerationFailure expected) {
            assertThat(AiGenerationFailure.fromStatus(status, code, type)).isEqualTo(expected);
        }
    }

    @Nested
    @DisplayName("응답을 받지 못한 실패")
    class Transport {

        @Test
        @DisplayName("연결 타임아웃은 응답 대기 타임아웃의 하위 타입이지만 요청이 전달되지 않은 실패로 구분한다")
        void connectTimeoutIsNotSent() {
            var exception = new ResourceAccessException("timeout", new HttpConnectTimeoutException("connect"));

            assertThat(AiGenerationFailure.fromTransport(exception)).isEqualTo(AiGenerationFailure.NOT_SENT);
        }

        @Test
        @DisplayName("연결 거부는 요청이 전달되지 않은 실패다")
        void connectionRefusedIsNotSent() {
            var exception = new ResourceAccessException("refused", new ConnectException("refused"));

            assertThat(AiGenerationFailure.fromTransport(exception)).isEqualTo(AiGenerationFailure.NOT_SENT);
        }

        @Test
        @DisplayName("응답 대기 타임아웃은 요청이 처리됐을 수 있는 실패다")
        void responseTimeoutIsNoResponse() {
            var exception = new ResourceAccessException("timeout", new HttpTimeoutException("read"));

            assertThat(AiGenerationFailure.fromTransport(exception)).isEqualTo(AiGenerationFailure.NO_RESPONSE);
        }

        @Test
        @DisplayName("입출력 오류 없이 응답 변환에 실패하면 받은 응답을 쓸 수 없는 실패다")
        void conversionFailureIsInvalidResponse() {
            var exception = new RestClientException("conversion", new IllegalStateException("malformed"));

            assertThat(AiGenerationFailure.fromTransport(exception)).isEqualTo(AiGenerationFailure.INVALID_RESPONSE);
        }
    }
}
