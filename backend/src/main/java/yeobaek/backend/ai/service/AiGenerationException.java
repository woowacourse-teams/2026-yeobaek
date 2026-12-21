package yeobaek.backend.ai.service;

import java.time.Duration;
import lombok.Getter;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiUnusableOutputs;

@Getter
class AiGenerationException extends RuntimeException {

    private final AiGenerationFailure failure;
    private final Integer providerStatus;
    private final Duration retryAfter;
    private AiProvider provider;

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

    // 실패를 처음 낸 제공자만 남긴다.
    AiGenerationException attributedTo(AiProvider provider) {
        if (this.provider == null) {
            this.provider = provider;
        }
        return this;
    }

    static AiUnusableOutputs countUnusableOutput(AiGenerationException failure, AiUnusableOutputs outputs) {
        if (failure == null || failure.failure != AiGenerationFailure.UNUSABLE_OUTPUT || failure.provider == null) {
            return outputs;
        }
        return outputs.plus(failure.provider);
    }
}
