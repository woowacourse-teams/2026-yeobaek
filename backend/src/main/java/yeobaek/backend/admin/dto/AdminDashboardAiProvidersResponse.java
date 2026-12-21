package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record AdminDashboardAiProvidersResponse(
        @Schema(description = "제공자별 현재 차단 상태") List<AdminDashboardAiProviderStateResponse> providers,
        @Schema(description = "최근 12개월의 월별 차단 집계, 오래된 달부터") List<AdminDashboardAiProviderMonthResponse> months
) {

    public AdminDashboardAiProvidersResponse {
        providers = List.copyOf(providers);
        months = List.copyOf(months);
    }
}
