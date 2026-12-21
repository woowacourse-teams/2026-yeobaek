package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.Map;

public record AiPersonaImageUploadResponse(
        @Schema(description = "업로드 성공 후 페르소나 저장에 사용할 이미지 UUID") String profileImageKey,
        @Schema(description = "파일 바이트를 PUT할 S3 서명 URL") String uploadUrl,
        @Schema(description = "업로드 URL 만료 시각") Instant expiresAt,
        @Schema(description = "S3 PUT 요청에 그대로 포함할 헤더") Map<String, String> requiredHeaders
) {
    public AiPersonaImageUploadResponse {
        requiredHeaders = Map.copyOf(requiredHeaders);
    }
}
