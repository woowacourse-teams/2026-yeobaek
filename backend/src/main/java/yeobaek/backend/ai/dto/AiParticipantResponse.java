package yeobaek.backend.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record AiParticipantResponse(
        @Schema(description = "질문 대상으로 지정할 모임의 AI 참여자 ID") Long aiParticipantId,
        @Schema(description = "공통 페르소나 ID") Long personaId,
        @Schema(description = "페르소나 이름") String name,
        @Schema(description = "프로필 이미지 URL") String profileImageUrl
) {
}
