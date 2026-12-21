package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import yeobaek.backend.ai.domain.AiUnusableOutput;

public record AdminAiUnusableOutputResponse(
        @Schema(description = "실패를 기록한 시각")
        LocalDateTime createdAt,
        @Schema(description = "출력을 낸 AI 서비스", example = "OPENAI")
        String provider,
        @Schema(description = "출력을 낸 모델. 기록되지 않았으면 null")
        String model,
        @Schema(description = "쓸 수 없다고 판단한 사유")
        String reason,
        @Schema(description = "AI 서비스가 낸 출력 원문. 받은 텍스트가 없으면 빈 문자열")
        String output
) {

    public static AdminAiUnusableOutputResponse of(AiUnusableOutput output) {
        return new AdminAiUnusableOutputResponse(output.getCreatedAt(), output.getProvider().name(),
                output.getModel(), output.getReason(), output.getOutput());
    }
}
