package yeobaek.backend.ai.service;

import java.time.Duration;
import lombok.Getter;

@Getter
class AiGenerationException extends RuntimeException {

    private final AiGenerationFailure failure;
    private final Integer providerStatus;
    private final Duration retryAfter;

    AiGenerationException(AiGenerationFailure failure, String message) {
        this(failure, message, null, null);
    }

    AiGenerationException(AiGenerationFailure failure, String message, Integer providerStatus, Throwable cause) {
        this(failure, message, providerStatus, null, cause);
    }

    AiGenerationException(AiGenerationFailure failure, String message, Integer providerStatus, Duration retryAfter,
                          Throwable cause) {
        super(message, cause);
        this.failure = failure;
        this.providerStatus = providerStatus;
        this.retryAfter = retryAfter;
    }
}
