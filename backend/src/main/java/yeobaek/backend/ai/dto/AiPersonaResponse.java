package yeobaek.backend.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record AiPersonaResponse(
        @Schema(description = "초대할 공통 페르소나 ID") Long personaId,
        @Schema(description = "페르소나 이름") String name,
        @Schema(description = "프로필 이미지 URL") String profileImageUrl
) {
}
