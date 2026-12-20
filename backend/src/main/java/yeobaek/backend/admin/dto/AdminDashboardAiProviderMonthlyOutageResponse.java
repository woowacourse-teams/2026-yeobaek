package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import yeobaek.backend.ai.domain.AiProvider;

public record AdminDashboardAiProviderMonthlyOutageResponse(
        @Schema(description = "AI 제공자") AiProvider provider,
        @Schema(description = "그 달에 걸친 차단 횟수") long openingCount,
        @Schema(description = "그 달 안의 총 차단 시간(밀리초)") long blockedMillis,
        @Schema(description = "가용률, 1 - 차단 시간 / 경과 시간 (0~1, 소수 여섯째 자리 내림)") BigDecimal availability
) {
}
