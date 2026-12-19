package yeobaek.backend.ai.domain;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Optional;

public record AiGenerationAttempts(LocalDateTime firstAttemptedAt, int consecutiveFailures) {

    private static final Duration RETRY_PERIOD = Duration.ofHours(4);

    public AiGenerationAttempts {
        Objects.requireNonNull(firstAttemptedAt, "첫 시도 시각이 필요합니다.");
        if (consecutiveFailures < 0) {
            throw new IllegalArgumentException("연속 실패 수는 0 이상이어야 합니다.");
        }
    }

    public Optional<LocalDateTime> nextAttemptAfterFailure(AiRetryBackoff backoff, LocalDateTime failedAt,
                                                           Duration retryAfter, AiRetryJitter jitter) {
        if (isRetryPeriodOverAt(failedAt)) {
            return Optional.empty();
        }
        if (retryAfter != null) {
            return Optional.of(failedAt.plus(retryAfter));
        }
        return Optional.of(failedAt.plus(jitter.shorten(backoff.delayAfter(consecutiveFailures + 1))));
    }

    public boolean isRetryPeriodOverAt(LocalDateTime at) {
        return !at.isBefore(firstAttemptedAt.plus(RETRY_PERIOD));
    }
}
