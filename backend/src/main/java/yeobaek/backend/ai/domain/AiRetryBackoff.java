package yeobaek.backend.ai.domain;

import java.time.Duration;

public enum AiRetryBackoff {

    // 답변은 장애가 끝난 뒤 최대한 빨리 성공해야 하므로 간격 상한을 짧게 둔다.
    REPLY(Duration.ofMillis(500), Duration.ofMinutes(1));

    private static final double MAX_JITTER_RATIO = 0.25;
    // 상한에 닿은 뒤로는 더 늘리지 않으므로, 시프트가 넘치지 않을 만큼만 배수를 키운다.
    private static final int MAX_DOUBLINGS = 20;

    private final Duration initialDelay;
    private final Duration maxDelay;

    AiRetryBackoff(Duration initialDelay, Duration maxDelay) {
        this.initialDelay = initialDelay;
        this.maxDelay = maxDelay;
    }

    /**
     * 연속 실패 수에 맞는 대기 시간. 실패마다 2배로 늘리고 상한에서 멈춘 뒤 최대 25%를 뺀다.
     *
     * @param jitter 0 이상 1 미만의 난수
     */
    Duration delayAfter(int consecutiveFailures, double jitter) {
        if (jitter < 0 || jitter >= 1) {
            throw new IllegalArgumentException("지터는 0 이상 1 미만이어야 합니다.");
        }
        long doubled = initialDelay.toMillis() << Math.min(consecutiveFailures - 1, MAX_DOUBLINGS);
        long capped = Math.min(doubled, maxDelay.toMillis());
        return Duration.ofMillis(Math.round(capped * (1 - MAX_JITTER_RATIO * jitter)));
    }
}
