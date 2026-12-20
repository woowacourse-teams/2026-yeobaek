package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

public record AdminDashboardAiProviderConcurrentSegmentsResponse(
        @Schema(description = "동시에 막힌 제공자 수의 하한 k") int minimumBlockedProviders,
        @Schema(description = "그 달 안에서 k곳 이상 동시에 막힌 구간 수") int segmentCount,
        @Schema(description = "최장 구간의 지속 시간(밀리초), 구간이 없으면 null") Long longestMillis,
        @Schema(description = "최장 구간의 시작 시각, 구간이 없으면 null") LocalDateTime longestStartedAt
) {
}
