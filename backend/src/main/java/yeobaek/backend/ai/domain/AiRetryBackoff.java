package yeobaek.backend.ai.domain;

import java.time.Duration;

public enum AiRetryBackoff {

    REPLY(Duration.ofMillis(500), Duration.ofMinutes(1)),
    AUTO_COMMENT(Duration.ofMillis(500), Duration.ofMinutes(1)),
    PROVIDER_PROBE(Duration.ofMillis(500), Duration.ofMinutes(1));

    private final Duration initialDelay;
    private final Duration maxDelay;

    AiRetryBackoff(Duration initialDelay, Duration maxDelay) {
        this.initialDelay = initialDelay;
        this.maxDelay = maxDelay;
    }

    public Duration delayAfter(int consecutiveFailures) {
        Duration delay = initialDelay;
        for (int failure = 1; failure < consecutiveFailures && delay.compareTo(maxDelay) < 0; failure++) {
            delay = delay.multipliedBy(2);
        }
        return delay.compareTo(maxDelay) < 0 ? delay : maxDelay;
    }
}
