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

    /**
     * 이번 실패 뒤 다시 시도할 시각을 정한다. 첫 시도부터 재시도 기간이 지났으면 비어 있다.
     *
     * @param retryAfter 제공자가 기다리라고 응답한 시간. 없으면 {@code null}이다.
     * @param jitter     0 이상 1 미만의 난수
     */
    public Optional<LocalDateTime> nextAttemptAfterFailure(AiRetryBackoff backoff, LocalDateTime failedAt,
                                                           Duration retryAfter, double jitter) {
        Duration delay = backoff.delayAfter(consecutiveFailures + 1, jitter);
        if (!failedAt.isBefore(firstAttemptedAt.plus(RETRY_PERIOD))) {
            return Optional.empty();
        }
        return Optional.of(failedAt.plus(retryAfter == null ? delay : retryAfter));
    }
}
