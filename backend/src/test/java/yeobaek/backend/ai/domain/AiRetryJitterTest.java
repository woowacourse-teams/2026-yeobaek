package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class AiRetryJitterTest {

    private static final Duration DELAY = Duration.ofMinutes(1);

    @ParameterizedTest(name = "표본 {0}")
    @ValueSource(doubles = {-0.1, 1.0})
    @DisplayName("지터 표본은 0 이상 1 미만이어야 한다")
    void rejectsSampleOutOfRange(double sample) {
        assertThatThrownBy(() -> new AiRetryJitter(sample)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("표본이 0이면 대기 시간을 줄이지 않는다")
    void keepsDelayWithoutJitter() {
        assertThat(AiRetryJitter.NONE.shorten(DELAY)).isEqualTo(DELAY);
    }

    @Test
    @DisplayName("대기 시간을 최대 25%까지만 줄인다")
    void shortensDelayUpToQuarter() {
        assertThat(new AiRetryJitter(0.999_999).shorten(DELAY))
                .isGreaterThanOrEqualTo(Duration.ofSeconds(45)).isLessThan(DELAY);
    }

    @Test
    @DisplayName("무작위 지터도 대기 시간을 25%보다 많이 줄이지 않는다")
    void randomJitterStaysInRange() {
        assertThat(AiRetryJitter.random().shorten(DELAY)).isBetween(Duration.ofSeconds(45), DELAY);
    }
}
