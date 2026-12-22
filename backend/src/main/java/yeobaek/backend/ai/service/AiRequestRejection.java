package yeobaek.backend.ai.service;

import java.io.Serializable;
import org.slf4j.spi.LoggingEventBuilder;

// 제공자가 요청을 거부한 원인을 오류 메시지 없이 상태 코드와 오류 식별자로만 나눈다. 메시지에는 입력 원문이 섞일 수 있다.
record AiRequestRejection(Cause cause, String errorCode, String errorParam) implements Serializable {

    static final String BLOCKED_PROMPT_CODE = "invalid_prompt";
    private static final String CONTEXT_LENGTH_CODE = "context_length_exceeded";
    private static final String INPUT_PARAM = "input";
    private static final String INSTRUCTIONS_PARAM = "instructions";
    private static final int NOT_FOUND_STATUS = 404;
    private static final int CONTENT_TOO_LARGE_STATUS = 413;

    static AiRequestRejection of(int status, String errorCode, String errorParam) {
        return new AiRequestRejection(causeOf(status, errorCode, errorParam), errorCode, errorParam);
    }

    static AiRequestRejection blockedPrompt() {
        return new AiRequestRejection(Cause.POLICY_OR_INPUT, BLOCKED_PROMPT_CODE, "");
    }

    LoggingEventBuilder addTo(LoggingEventBuilder event) {
        LoggingEventBuilder detailed = event.addKeyValue("rejectionCause", cause.name());
        if (!errorCode.isBlank()) {
            detailed = detailed.addKeyValue("providerErrorCode", errorCode);
        }
        if (!errorParam.isBlank()) {
            detailed = detailed.addKeyValue("providerErrorParam", errorParam);
        }
        return detailed;
    }

    private static Cause causeOf(int status, String errorCode, String errorParam) {
        if (BLOCKED_PROMPT_CODE.equals(errorCode)) {
            return Cause.POLICY_OR_INPUT;
        }
        if (status == CONTENT_TOO_LARGE_STATUS || CONTEXT_LENGTH_CODE.equals(errorCode) || isInput(errorParam)) {
            return Cause.INPUT;
        }
        if (status == NOT_FOUND_STATUS || !errorParam.isBlank()) {
            return Cause.CONFIGURATION;
        }
        return Cause.UNKNOWN;
    }

    private static boolean isInput(String errorParam) {
        return INSTRUCTIONS_PARAM.equals(errorParam) || INPUT_PARAM.equals(errorParam)
                || errorParam.startsWith(INPUT_PARAM + "[");
    }

    enum Cause {
        CONFIGURATION,
        POLICY_OR_INPUT,
        INPUT,
        UNKNOWN
    }
}
