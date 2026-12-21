package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import yeobaek.backend.ai.service.AiGenerationRequest;

public record AdminAiGenerationRequestResponse(
        @Schema(description = "워커가 보내는 지시문(system)")
        String instructions,
        @Schema(description = "워커가 보내는 입력(user)")
        String input,
        @Schema(description = "응답 원문이 지켜야 할 출력 형식")
        String outputFormat
) {

    public static AdminAiGenerationRequestResponse of(AiGenerationRequest request) {
        if (request.isCancelled()) {
            return null;
        }
        return new AdminAiGenerationRequestResponse(request.instructions(), request.input(), request.outputFormat());
    }
}
