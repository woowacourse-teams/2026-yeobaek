package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import yeobaek.backend.ai.domain.AiPersona;

public record AdminAiPersonaCreateRequest(
        @Schema(description = "페르소나 이름, 1~100자") @NotBlank @Size(max = AiPersona.MAX_NAME_LENGTH) String name,
        @Schema(description = "AI 프로필 이미지의 저장 키") @NotBlank String profileImageKey,
        @Schema(description = "성격·말투·답변 방식에 대한 지침") @NotBlank String instructions
) {
}
