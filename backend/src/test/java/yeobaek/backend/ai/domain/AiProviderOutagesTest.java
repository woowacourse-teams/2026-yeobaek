package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static yeobaek.backend.ai.domain.AiProvider.ANTHROPIC;
import static yeobaek.backend.ai.domain.AiProvider.GEMINI;
import static yeobaek.backend.ai.domain.AiProvider.OPENAI;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiProviderOutagesTest {

    private static final LocalDateTime NOVEMBER = LocalDateTime.of(2026, 11, 1, 0, 0);
    private static final LocalDateTime DECEMBER = LocalDateTime.of(2026, 12, 1, 0, 0);
    private static final LocalDateTime JANUARY = LocalDateTime.of(2027, 1, 1, 0, 0);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 20, 12, 0);

    @Test
    @DisplayName("월을 걸친 차단은 시간을 월마다 나눠 세고 두 달 모두 한 번으로 센다")
    void splitAcrossMonths() {
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, DECEMBER.minusHours(1), DECEMBER.plusHours(2))), NOW);

        assertThat(outages.blockedTime(OPENAI, NOVEMBER, DECEMBER)).isEqualTo(Duration.ofHours(1));
        assertThat(outages.blockedTime(OPENAI, DECEMBER, NOW)).isEqualTo(Duration.ofHours(2));
        assertThat(outages.countOpenings(OPENAI, NOVEMBER, DECEMBER)).isOne();
        assertThat(outages.countOpenings(OPENAI, DECEMBER, NOW)).isOne();
    }

    @Test
    @DisplayName("달이 시작하는 순간 풀린 차단은 그 달에 세지 않는다")
    void excludeOpeningClosedAtMonthStart() {
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, DECEMBER.minusHours(1), DECEMBER)), NOW);

        assertThat(outages.countOpenings(OPENAI, DECEMBER, NOW)).isZero();
        assertThat(outages.blockedTime(OPENAI, DECEMBER, NOW)).isZero();
        assertThat(outages.openingsWithin(DECEMBER, NOW)).isEmpty();
    }

    @Test
    @DisplayName("아직 막혀 있는 차단은 현재 시각까지의 시간으로 센다")
    void countOpenOpeningUntilNow() {
        var open = opening(GEMINI, NOW.minusMinutes(30), null);
        var outages = new AiProviderOutages(List.of(open), NOW);

        assertThat(outages.blockedTime(GEMINI, DECEMBER, NOW)).isEqualTo(Duration.ofMinutes(30));
        assertThat(outages.durationOf(open)).isEqualTo(Duration.ofMinutes(30));
        assertThat(outages.endOf(open)).isEqualTo(NOW);
    }

    @Test
    @DisplayName("몇 초짜리 차단도 횟수와 시간에 그대로 반영한다")
    void keepShortOpenings() {
        var outages = new AiProviderOutages(List.of(
                opening(ANTHROPIC, DECEMBER.plusDays(3), DECEMBER.plusDays(3).plusSeconds(2))), NOW);

        assertThat(outages.countOpenings(ANTHROPIC, DECEMBER, NOW)).isOne();
        assertThat(outages.blockedTime(ANTHROPIC, DECEMBER, NOW)).isEqualTo(Duration.ofSeconds(2));
    }

    @Test
    @DisplayName("같은 제공자의 맞닿거나 겹친 구간은 시간을 한 번만 세고 동시 차단 수를 늘리지 않는다")
    void mergeSameProviderPeriods() {
        LocalDateTime start = DECEMBER.plusDays(1);
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, start, start.plusMinutes(10)),
                opening(OPENAI, start.plusMinutes(10), start.plusMinutes(20)),
                opening(OPENAI, start.plusMinutes(15), start.plusMinutes(25))), NOW);

        assertThat(outages.countOpenings(OPENAI, DECEMBER, NOW)).isEqualTo(3);
        assertThat(outages.blockedTime(OPENAI, DECEMBER, NOW)).isEqualTo(Duration.ofMinutes(25));
        assertThat(outages.concurrentOutages(DECEMBER, NOW)).containsExactly(
                new AiProviderConcurrentOutage(1, Duration.ofMinutes(25), 1, Duration.ofMinutes(25), start),
                new AiProviderConcurrentOutage(2, Duration.ZERO, 0, null, null),
                new AiProviderConcurrentOutage(3, Duration.ZERO, 0, null, null));
    }

    @Test
    @DisplayName("겹친 차단은 k곳 이상 동시에 막힌 시간으로 나눠 센다")
    void sweepOverlappingProviders() {
        LocalDateTime start = DECEMBER.plusDays(2);
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, start, start.plusMinutes(10)),
                opening(ANTHROPIC, start.plusMinutes(5), start.plusMinutes(15)),
                opening(GEMINI, start.plusMinutes(8), start.plusMinutes(9))), NOW);

        assertThat(outages.concurrentOutages(DECEMBER, NOW)).containsExactly(
                new AiProviderConcurrentOutage(1, Duration.ofMinutes(15), 1, Duration.ofMinutes(15), start),
                new AiProviderConcurrentOutage(2, Duration.ofMinutes(5), 1, Duration.ofMinutes(5),
                        start.plusMinutes(5)),
                new AiProviderConcurrentOutage(3, Duration.ofMinutes(1), 1, Duration.ofMinutes(1),
                        start.plusMinutes(8)));
    }

    @Test
    @DisplayName("한 곳이 풀리는 순간 다른 곳이 막히면 1곳 이상 차단을 한 구간으로 본다")
    void keepSegmentWhenProvidersHandOver() {
        LocalDateTime start = DECEMBER.plusDays(2);
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, start, start.plusMinutes(10)),
                opening(ANTHROPIC, start.plusMinutes(10), start.plusMinutes(12))), NOW);

        assertThat(outages.concurrentOutages(DECEMBER, NOW).getFirst())
                .isEqualTo(new AiProviderConcurrentOutage(1, Duration.ofMinutes(12), 1, Duration.ofMinutes(12), start));
    }

    @Test
    @DisplayName("구간 수를 세고 가장 긴 구간의 길이와 시작 시각을 고른다")
    void pickLongestSegment() {
        LocalDateTime first = DECEMBER.plusDays(1);
        LocalDateTime second = DECEMBER.plusDays(5);
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, first, first.plusMinutes(3)),
                opening(GEMINI, second, second.plusMinutes(7))), NOW);

        assertThat(outages.concurrentOutages(DECEMBER, NOW).getFirst())
                .isEqualTo(new AiProviderConcurrentOutage(1, Duration.ofMinutes(10), 2, Duration.ofMinutes(7), second));
    }

    @Test
    @DisplayName("동시 차단은 조회 기간 안의 시간만 세고, 월을 걸친 구간은 그 달의 시작부터 본다")
    void clipConcurrentOutagesToWindow() {
        var outages = new AiProviderOutages(List.of(
                opening(OPENAI, DECEMBER.minusHours(1), DECEMBER.plusHours(1)),
                opening(GEMINI, DECEMBER.minusHours(2), DECEMBER.plusMinutes(30))), NOW);

        assertThat(outages.concurrentOutages(DECEMBER, JANUARY)).containsExactly(
                new AiProviderConcurrentOutage(1, Duration.ofHours(1), 1, Duration.ofHours(1), DECEMBER),
                new AiProviderConcurrentOutage(2, Duration.ofMinutes(30), 1, Duration.ofMinutes(30), DECEMBER),
                new AiProviderConcurrentOutage(3, Duration.ZERO, 0, null, null));
    }

    @Test
    @DisplayName("기간 안의 차단 이력을 시작 시각 최근순으로 돌려준다")
    void listOpeningsRecentFirst() {
        var older = opening(OPENAI, DECEMBER.plusDays(1), DECEMBER.plusDays(1).plusMinutes(1));
        var newer = opening(GEMINI, DECEMBER.plusDays(2), null);
        var outside = opening(ANTHROPIC, NOVEMBER.plusDays(1), NOVEMBER.plusDays(1).plusMinutes(1));
        var outages = new AiProviderOutages(List.of(older, outside, newer), NOW);

        assertThat(outages.openingsWithin(DECEMBER, NOW)).containsExactly(newer, older);
    }

    private AiProviderCircuitOpening opening(AiProvider provider, LocalDateTime openedAt, LocalDateTime closedAt) {
        var opening = new AiProviderCircuitOpening(provider, "SERVER_ERROR", openedAt);
        if (closedAt != null) {
            opening.close(closedAt);
        }
        return opening;
    }
}
