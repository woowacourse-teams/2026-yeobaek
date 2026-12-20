package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import yeobaek.backend.ai.service.AiGenerationSubmission;

public record AdminAiJobSubmissionResponse(
        @Schema(description = "SUCCEEDED(게시함) 또는 CANCELLED(질문 삭제·AI 추방으로 작업 취소)")
        String jobStatus,
        @Schema(description = "게시한 댓글 ID. 취소됐으면 null")
        Long commentId,
        @Schema(description = "취소 사유. 게시했으면 null")
        String cancelReason
) {
    public static AdminAiJobSubmissionResponse of(AiGenerationSubmission submission) {
        String status = submission.commentId() == null ? "CANCELLED" : "SUCCEEDED";
        return new AdminAiJobSubmissionResponse(status, submission.commentId(), submission.cancelReason());
    }
}
