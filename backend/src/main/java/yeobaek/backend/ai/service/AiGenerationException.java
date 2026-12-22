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
    private AiRequestRejection rejection;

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

    AiGenerationException rejectedBy(AiRequestRejection rejection) {
        this.rejection = rejection;
        return this;
    }

    // 거부된 요청도 함께 센다. 한 작업의 입력만 거부되면 회복 확인은 성공하므로, 세지 않으면 그 작업이 제공자를 번갈아 계속 끊는다.
    static AiUnusableOutputs countUnusableOutput(AiGenerationException failure, AiUnusableOutputs outputs) {
        if (failure == null || !failure.usesUpProviderChance() || failure.provider == null) {
            return outputs;
        }
        return outputs.plus(failure.provider);
    }

    private boolean usesUpProviderChance() {
        return failure == AiGenerationFailure.UNUSABLE_OUTPUT || failure == AiGenerationFailure.INVALID_REQUEST;
    }
}
