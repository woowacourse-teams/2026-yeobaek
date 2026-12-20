package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record AdminAiJobResponseSubmitRequest(
        @Schema(description = "다른 AI 서비스가 같은 요청에 돌려준 응답 원문. 답변은 댓글 내용, 자동 댓글은 {\"sentenceNumber\":1,\"content\":\"...\"} JSON")
        @NotBlank String responseText
) {
}
