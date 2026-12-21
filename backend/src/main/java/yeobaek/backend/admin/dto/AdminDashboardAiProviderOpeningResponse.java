package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import yeobaek.backend.ai.domain.AiProvider;

public record AdminDashboardAiProviderOpeningResponse(
        @Schema(description = "AI 제공자") AiProvider provider,
        @Schema(description = "막힌 원인") String cause,
        @Schema(description = "막힌 시각") LocalDateTime openedAt,
        @Schema(description = "풀린 시각, 아직 막혀 있으면 null") LocalDateTime closedAt,
        @Schema(description = "지속 시간(밀리초), 아직 막혀 있으면 조회 시각까지") long durationMillis
) {
}
