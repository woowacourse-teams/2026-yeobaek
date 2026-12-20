package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;

public record AdminDashboardAiProviderConcurrentOutageResponse(
        @Schema(description = "동시에 막힌 제공자 수의 하한 k") int minimumBlockedProviders,
        @Schema(description = "k곳 이상 동시에 막힌 누적 시간(밀리초)") long blockedMillis,
        @Schema(description = "경과 시간 대비 비율 (0~1, 소수 여섯째 자리 올림)") BigDecimal ratio
) {
}
