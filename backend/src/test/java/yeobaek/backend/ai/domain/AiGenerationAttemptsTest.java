package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiGenerationAttemptsTest {

    private static final LocalDateTime FIRST_ATTEMPTED_AT = LocalDateTime.of(2026, 12, 16, 9, 0);
    private static final LocalDateTime FAILED_AT = FIRST_ATTEMPTED_AT.plusMinutes(10);

    @ParameterizedTest(name = "연속 {0}번째 실패 뒤 {1}ms를 기다린다")
    @CsvSource({"1, 500", "2, 1000", "7, 32000", "8, 60000", "40, 60000"})
    @DisplayName("답변은 지터가 없으면 0.5초에서 실패마다 2배로 늘리고 1분에서 멈춘다")
    void doublesReplyDelayUpToOneMinute(int failures, long expectedMillis) {
        var attempts = new AiGenerationAttempts(FIRST_ATTEMPTED_AT, failures - 1);

        assertThat(attempts.nextAttemptAfterFailure(AiRetryBackoff.REPLY, FAILED_AT, null, 0))
                .contains(FAILED_AT.plus(Duration.ofMillis(expectedMillis)));
    }

    @Test
    @DisplayName("지터는 대기 시간에서 최대 25%를 뺀다")
    void subtractsJitterUpToQuarter() {
        var attempts = new AiGenerationAttempts(FIRST_ATTEMPTED_AT, 10);

        LocalDateTime nextAttemptAt = attempts.nextAttemptAfterFailure(
                AiRetryBackoff.REPLY, FAILED_AT, null, 0.999_999).orElseThrow();

        assertThat(Duration.between(FAILED_AT, nextAttemptAt))
                .isGreaterThanOrEqualTo(Duration.ofSeconds(45)).isLessThan(Duration.ofMinutes(1));
    }

    @Test
    @DisplayName("제공자가 기다릴 시간을 알려 주면 그 시간 뒤에 다시 시도한다")
    void followsRetryAfter() {
        var attempts = new AiGenerationAttempts(FIRST_ATTEMPTED_AT, 0);

        assertThat(attempts.nextAttemptAfterFailure(AiRetryBackoff.REPLY, FAILED_AT, Duration.ofMinutes(3), 0.5))
                .contains(FAILED_AT.plusMinutes(3));
    }

    @Test
    @DisplayName("첫 시도부터 4시간이 지나면 더 재시도하지 않는다")
    void stopsAfterFourHours() {
        var attempts = new AiGenerationAttempts(FIRST_ATTEMPTED_AT, 25);
        LocalDateTime periodEnd = FIRST_ATTEMPTED_AT.plusHours(4);

        assertThat(attempts.nextAttemptAfterFailure(AiRetryBackoff.REPLY, periodEnd, null, 0)).isEmpty();
        assertThat(attempts.nextAttemptAfterFailure(AiRetryBackoff.REPLY, periodEnd.minusSeconds(1), null, 0))
                .isPresent();
    }
}
