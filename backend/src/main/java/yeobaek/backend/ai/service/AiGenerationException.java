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
    private String model;
    private String output;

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

    AiGenerationException attributedTo(AiProvider provider) {
        this.provider = provider;
        return this;
    }

    AiGenerationException attributedTo(AiProvider provider, String model) {
        this.model = model;
        return attributedTo(provider);
    }

    AiGenerationException withOutput(String output) {
        this.output = output;
        return this;
    }

    static AiUnusableOutputs countUnusableOutput(AiGenerationException failure, AiUnusableOutputs outputs) {
        if (failure == null || failure.failure != AiGenerationFailure.UNUSABLE_OUTPUT || failure.provider == null) {
            return outputs;
        }
        return outputs.plus(failure.provider);
    }
}
