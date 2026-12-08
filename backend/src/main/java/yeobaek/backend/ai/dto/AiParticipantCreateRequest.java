package yeobaek.backend.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record AiParticipantCreateRequest(
        @Schema(description = "초대할 공통 페르소나 ID") @NotNull Long personaId
) {
}
