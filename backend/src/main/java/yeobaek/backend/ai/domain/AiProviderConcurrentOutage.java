package yeobaek.backend.ai.domain;

import java.time.Duration;
import java.time.LocalDateTime;

public record AiProviderConcurrentOutage(
        int minimumBlockedProviders,
        Duration blockedTime,
        int segmentCount,
        Duration longestSegment,
        LocalDateTime longestSegmentStartedAt
) {
}
