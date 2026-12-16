package yeobaek.backend.ai.domain;

import java.time.Duration;

public enum AiRetryBackoff {

    // 답변은 장애가 끝난 뒤 최대한 빨리 성공해야 하므로 간격 상한을 짧게 둔다.
    REPLY(Duration.ofMillis(500), Duration.ofMinutes(1));

    // 상한에 닿은 뒤로는 더 늘리지 않으므로, 시프트가 넘치지 않을 만큼만 배수를 키운다.
    private static final int MAX_DOUBLINGS = 20;

    private final Duration initialDelay;
    private final Duration maxDelay;

    AiRetryBackoff(Duration initialDelay, Duration maxDelay) {
        this.initialDelay = initialDelay;
        this.maxDelay = maxDelay;
    }

    Duration delayAfter(int consecutiveFailures) {
        long doubled = initialDelay.toMillis() << Math.min(consecutiveFailures - 1, MAX_DOUBLINGS);
        return Duration.ofMillis(Math.min(doubled, maxDelay.toMillis()));
    }
}
