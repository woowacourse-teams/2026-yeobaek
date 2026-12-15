package yeobaek.backend.publicroom.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PublicRoomPreciseProgressUpdateRequest(
        @Schema(description = "열람한 문단 ID") @NotNull Long passageId,
        @Schema(description = "열람한 문장 ID") @NotNull @Positive Long sentenceId,
        @Schema(description = "문장 원문 기준 0부터 시작하는 UTF-16 글자 위치") @NotNull Integer characterOffset
) {
}
