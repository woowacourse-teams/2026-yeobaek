package yeobaek.backend.ai.domain;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

public record AiRetryJitter(double sample) {

    public static final AiRetryJitter NONE = new AiRetryJitter(0);
    private static final double MAX_REDUCTION_RATIO = 0.25;

    public AiRetryJitter {
        if (sample < 0 || sample >= 1) {
            throw new IllegalArgumentException("지터 표본은 0 이상 1 미만이어야 합니다.");
        }
    }

    public static AiRetryJitter random() {
        return new AiRetryJitter(ThreadLocalRandom.current().nextDouble());
    }

    public Duration shorten(Duration delay) {
        return Duration.ofMillis(Math.round(delay.toMillis() * (1 - MAX_REDUCTION_RATIO * sample)));
    }
}
