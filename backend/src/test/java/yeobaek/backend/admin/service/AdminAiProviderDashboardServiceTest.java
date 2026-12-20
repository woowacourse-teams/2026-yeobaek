package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderConcurrentOutageResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderConcurrentSegmentsResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthlyOutageResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderOpeningResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderStateResponse;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuit;
import yeobaek.backend.ai.domain.AiProviderCircuitOpening;
import yeobaek.backend.ai.repository.AiProviderCircuitOpeningRepository;
import yeobaek.backend.ai.repository.AiProviderCircuitRepository;

@ExtendWith(MockitoExtension.class)
class AdminAiProviderDashboardServiceTest {

    private static final LocalDateTime DECEMBER = LocalDateTime.of(2026, 12, 1, 0, 0);
    private static final LocalDateTime NOW = DECEMBER.plusDays(10);

    @Mock
    private AiProviderCircuitRepository circuitRepository;

    @Mock
    private AiProviderCircuitOpeningRepository openingRepository;

    @InjectMocks
    private AdminAiProviderDashboardService service;

    @Test
    @DisplayName("최근 12개월을 오래된 달부터 집계하고 이번 달은 현재 시각까지를 분모로 쓴다")
    void summarizeTwelveMonths() {
        LocalDateTime firstMonth = LocalDateTime.of(2026, 1, 1, 0, 0);
        when(openingRepository.findOverlapping(firstMonth, NOW)).thenReturn(List.of());

        var response = service.findProviderOutages(NOW);

        assertThat(response.months()).extracting(AdminDashboardAiProviderMonthResponse::month)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 12)
                        .mapToObj(month -> YearMonth.of(2026, month)).toList());
        assertThat(response.months().get(10).elapsedMillis()).isEqualTo(Duration.ofDays(30).toMillis());
        assertThat(response.months().getLast().elapsedMillis()).isEqualTo(Duration.ofDays(10).toMillis());
    }

    @Test
    @DisplayName("제공자별 차단 횟수·시간·가용률과 k곳 이상 동시 차단 시간·비율을 집계한다")
    void summarizeMonthOutages() {
        when(openingRepository.findOverlapping(LocalDateTime.of(2026, 1, 1, 0, 0), NOW)).thenReturn(List.of(
                opening(AiProvider.OPENAI, DECEMBER.plusDays(1), DECEMBER.plusDays(1).plusHours(24)),
                opening(AiProvider.ANTHROPIC, DECEMBER.plusDays(1).plusHours(12), DECEMBER.plusDays(2).plusHours(12))));

        var december = service.findProviderOutages(NOW).months().getLast();

        assertThat(december.providers()).extracting(
                        AdminDashboardAiProviderMonthlyOutageResponse::provider,
                        AdminDashboardAiProviderMonthlyOutageResponse::openingCount,
                        AdminDashboardAiProviderMonthlyOutageResponse::blockedMillis,
                        AdminDashboardAiProviderMonthlyOutageResponse::availability)
                .containsExactly(
                        tuple(AiProvider.OPENAI, 1L, Duration.ofDays(1).toMillis(), new BigDecimal("0.900000")),
                        tuple(AiProvider.ANTHROPIC, 1L, Duration.ofDays(1).toMillis(), new BigDecimal("0.900000")),
                        tuple(AiProvider.GEMINI, 0L, 0L, new BigDecimal("1.000000")));
        assertThat(december.concurrent()).containsExactly(
                new AdminDashboardAiProviderConcurrentOutageResponse(1, Duration.ofHours(36).toMillis(),
                        new BigDecimal("0.150000")),
                new AdminDashboardAiProviderConcurrentOutageResponse(2, Duration.ofHours(12).toMillis(),
                        new BigDecimal("0.050000")),
                new AdminDashboardAiProviderConcurrentOutageResponse(3, 0, new BigDecimal("0.000000")));
    }

    @Test
    @DisplayName("짧은 차단도 비율이 0으로, 가용률이 100%로 보이지 않도록 반올림 방향을 정한다")
    void roundShortOutagesVisibly() {
        when(openingRepository.findOverlapping(LocalDateTime.of(2026, 1, 1, 0, 0), NOW)).thenReturn(List.of(
                opening(AiProvider.GEMINI, DECEMBER.plusDays(2), DECEMBER.plusDays(2).plusNanos(100_000_000))));

        var december = service.findProviderOutages(NOW).months().getLast();

        assertThat(december.providers().getLast().availability()).isEqualByComparingTo("0.999999");
        assertThat(december.concurrent().getFirst().ratio()).isEqualByComparingTo("0.000001");
    }

    @Test
    @DisplayName("기록이 없는 제공자는 막히지 않은 것으로, 막힌 제공자는 시각·원인·다음 회복 확인 시각을 보여 준다")
    void showCurrentStates() {
        var open = new AiProviderCircuit(AiProvider.ANTHROPIC);
        open.recordFailure(true, NOW.minusMinutes(5), Duration.ofMinutes(1));
        var closed = new AiProviderCircuit(AiProvider.GEMINI);
        when(circuitRepository.findAll()).thenReturn(List.of(open, closed));
        when(openingRepository.findByClosedAtIsNull()).thenReturn(List.of(
                new AiProviderCircuitOpening(AiProvider.ANTHROPIC, "RATE_LIMITED", NOW.minusMinutes(5))));

        var response = service.findProviderOutages(NOW);

        assertThat(response.providers()).containsExactly(
                new AdminDashboardAiProviderStateResponse(AiProvider.OPENAI, false, null, null, null),
                new AdminDashboardAiProviderStateResponse(AiProvider.ANTHROPIC, true, NOW.minusMinutes(5),
                        "RATE_LIMITED", NOW.minusMinutes(4)),
                new AdminDashboardAiProviderStateResponse(AiProvider.GEMINI, false, null, null, null));
    }

    @Test
    @DisplayName("고른 달의 차단 이력을 최근순으로, 동시 차단은 k별 구간 수와 최장 구간으로 보여 준다")
    void findMonthDetail() {
        LocalDateTime first = DECEMBER.plusDays(1);
        LocalDateTime second = DECEMBER.plusDays(3);
        when(openingRepository.findOverlapping(DECEMBER, NOW)).thenReturn(List.of(
                opening(AiProvider.OPENAI, first, first.plusMinutes(2)),
                opening(AiProvider.GEMINI, second, null)));

        var response = service.findMonthOutages(YearMonth.of(2026, 12), NOW);

        assertThat(response.month()).isEqualTo(YearMonth.of(2026, 12));
        assertThat(response.openings()).containsExactly(
                new AdminDashboardAiProviderOpeningResponse(AiProvider.GEMINI, "SERVER_ERROR", second, null,
                        Duration.ofDays(7).toMillis()),
                new AdminDashboardAiProviderOpeningResponse(AiProvider.OPENAI, "SERVER_ERROR", first,
                        first.plusMinutes(2), Duration.ofMinutes(2).toMillis()));
        assertThat(response.concurrent()).containsExactly(
                new AdminDashboardAiProviderConcurrentSegmentsResponse(1, 2, Duration.ofDays(7).toMillis(), second),
                new AdminDashboardAiProviderConcurrentSegmentsResponse(2, 0, null, null),
                new AdminDashboardAiProviderConcurrentSegmentsResponse(3, 0, null, null));
    }

    @Test
    @DisplayName("지난달은 그 달 끝까지를 조회 범위로 쓴다")
    void findPastMonthUntilMonthEnd() {
        LocalDateTime november = LocalDateTime.of(2026, 11, 1, 0, 0);
        when(openingRepository.findOverlapping(november, DECEMBER)).thenReturn(List.of());

        var response = service.findMonthOutages(YearMonth.of(2026, 11), NOW);

        assertThat(response.openings()).isEmpty();
        assertThat(response.concurrent()).hasSize(AiProvider.values().length);
    }

    private AiProviderCircuitOpening opening(AiProvider provider, LocalDateTime openedAt, LocalDateTime closedAt) {
        var opening = new AiProviderCircuitOpening(provider, "SERVER_ERROR", openedAt);
        if (closedAt != null) {
            opening.close(closedAt);
        }
        return opening;
    }
}
