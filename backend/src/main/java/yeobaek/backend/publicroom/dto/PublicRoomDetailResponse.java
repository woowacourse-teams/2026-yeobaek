package yeobaek.backend.publicroom.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import yeobaek.backend.club.dto.ClubBookResponse;

public record PublicRoomDetailResponse(
        Long publicRoomId,
        ClubBookResponse book,
        @Schema(description = "내 정밀 진도 (저장된 읽기 기록이 없으면 null)", nullable = true)
        PublicRoomDetailedProgressResponse myProgress,
        LocalDateTime lastVisitedAt
) {
}
