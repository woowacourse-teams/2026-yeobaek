package yeobaek.backend.ai.service;

import lombok.Getter;

@Getter
class AiGenerationException extends RuntimeException {

    private final AiGenerationFailure failure;
    // 외부 AI가 오류 상태 코드로 응답했을 때만 있다.
    private final Integer providerStatus;

    AiGenerationException(AiGenerationFailure failure, String message) {
        this(failure, message, null, null);
    }

    AiGenerationException(AiGenerationFailure failure, String message, Integer providerStatus, Throwable cause) {
        super(message, cause);
        this.failure = failure;
        this.providerStatus = providerStatus;
    }
}
