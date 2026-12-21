package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.YearMonth;
import java.util.List;

public record AdminDashboardAiProviderMonthDetailResponse(
        @Schema(description = "조회한 달", example = "2026-12") YearMonth month,
        @Schema(description = "그 달에 걸친 차단 이력, 시작 시각 최근순") List<AdminDashboardAiProviderOpeningResponse> openings,
        @Schema(description = "k곳 이상 동시 차단 구간, k 오름차순") List<AdminDashboardAiProviderConcurrentSegmentsResponse> concurrent
) {

    public AdminDashboardAiProviderMonthDetailResponse {
        openings = List.copyOf(openings);
        concurrent = List.copyOf(concurrent);
    }
}
