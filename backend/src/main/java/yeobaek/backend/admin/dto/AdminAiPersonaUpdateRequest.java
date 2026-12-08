package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Size;
import yeobaek.backend.ai.domain.AiPersona;

public record AdminAiPersonaUpdateRequest(
        @Schema(description = "새 이름, 1~100자. 생략·null이면 유지", nullable = true)
        @Size(max = AiPersona.MAX_NAME_LENGTH) String name,
        @Schema(description = "교체할 AI 프로필 이미지의 저장 키. 생략·null이면 유지", nullable = true)
        String profileImageKey,
        @Schema(description = "새 답변 지침. 생략·null이면 유지", nullable = true) String instructions
) {
}
