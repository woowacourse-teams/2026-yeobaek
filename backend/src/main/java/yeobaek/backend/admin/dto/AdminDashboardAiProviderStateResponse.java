package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import yeobaek.backend.ai.domain.AiProvider;

public record AdminDashboardAiProviderStateResponse(
        @Schema(description = "AI 제공자") AiProvider provider,
        @Schema(description = "지금 막혀 있는지 여부") boolean blocked,
        @Schema(description = "막힌 시각, 막혀 있지 않으면 null") LocalDateTime openedAt,
        @Schema(description = "막힌 원인, 막혀 있지 않으면 null") String cause,
        @Schema(description = "다음 회복 확인 시각, 막혀 있지 않으면 null") LocalDateTime nextProbeAt
) {
}
