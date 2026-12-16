package yeobaek.backend.ai.domain;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

// 같은 장애로 함께 실패한 작업들이 같은 시각에 다시 몰리지 않도록 재시도 대기 시간을 무작위로 줄인다.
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

    Duration shorten(Duration delay) {
        return Duration.ofMillis(Math.round(delay.toMillis() * (1 - MAX_REDUCTION_RATIO * sample)));
    }
}
