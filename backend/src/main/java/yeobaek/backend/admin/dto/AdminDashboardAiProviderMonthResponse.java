package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.YearMonth;
import java.util.List;

public record AdminDashboardAiProviderMonthResponse(
        @Schema(description = "집계한 달", example = "2026-12") YearMonth month,
        @Schema(description = "그 달의 경과 시간(밀리초), 이번 달은 조회 시각까지") long elapsedMillis,
        @Schema(description = "제공자별 차단 집계") List<AdminDashboardAiProviderMonthlyOutageResponse> providers,
        @Schema(description = "k곳 이상 동시에 막힌 시간, k 오름차순") List<AdminDashboardAiProviderConcurrentOutageResponse> concurrent
) {

    public AdminDashboardAiProviderMonthResponse {
        providers = List.copyOf(providers);
        concurrent = List.copyOf(concurrent);
    }
}
