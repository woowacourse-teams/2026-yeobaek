package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiRequestRejectionTest {

    @ParameterizedTest(name = "{0} {1} {2} → {3}")
    @CsvSource({
            "404, model_not_found, '', CONFIGURATION",
            "404, not_found_error, '', CONFIGURATION",
            "400, unsupported_parameter, reasoning.effort, CONFIGURATION",
            "400, invalid_value, input_format, CONFIGURATION",
            "400, invalid_prompt, '', POLICY_OR_INPUT",
            "400, invalid_prompt, input, POLICY_OR_INPUT",
            "400, context_length_exceeded, '', INPUT",
            "400, invalid_type, input, INPUT",
            "400, invalid_value, input[0].content, INPUT",
            "400, string_above_max_length, instructions, INPUT",
            "413, request_too_large, '', INPUT",
            "400, invalid_request_error, '', UNKNOWN"
    })
    @DisplayName("상태 코드와 오류 식별자로 거부된 원인을 나누고, 알 수 없으면 추정하지 않는다")
    void classifiesCause(int status, String errorCode, String errorParam, AiRequestRejection.Cause expected) {
        assertThat(AiRequestRejection.of(status, errorCode, errorParam).cause()).isEqualTo(expected);
    }
}
