package yeobaek.backend.ai.service;

import lombok.Getter;

@Getter
class AiGenerationException extends RuntimeException {

    private final AiGenerationFailure failure;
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
