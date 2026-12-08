package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

public record AiPersonaImageUploadRequest(
        @Schema(description = "이미지 MIME 유형", allowableValues = {"image/jpeg", "image/png", "image/webp"})
        @NotNull String contentType,
        @Schema(description = "업로드할 파일 바이트 수, 1~5242880") @NotNull Long contentLength
) {
}
