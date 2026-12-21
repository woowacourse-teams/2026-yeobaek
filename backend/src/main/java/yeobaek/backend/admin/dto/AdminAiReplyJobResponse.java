package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import yeobaek.backend.ai.domain.AiReplyJob;

public record AdminAiReplyJobResponse(
        Long jobId,
        String status,
        Long clubId,
        Long questionCommentId,
        Long aiParticipantId,
        Long replyCommentId,
        LocalDateTime firstAttemptedAt,
        int consecutiveFailures,
        int recoveries,
        int claimCount,
        @Schema(description = "처리 중 서버가 멈춰 복구 상한에 이른 작업. 원인을 고치지 않고 재처리하면 서버를 다시 멈출 수 있다.")
        boolean recoveryLimitReached
) {
    public static AdminAiReplyJobResponse of(AiReplyJob job) {
        return new AdminAiReplyJobResponse(job.getId(), job.getStatus().name(), job.getClubId(),
                job.getQuestionCommentId(), job.getAiParticipantId(), job.getReplyCommentId(),
                job.getFirstAttemptedAt(), job.getConsecutiveFailures(), job.getClaim().getRecoveries(),
                job.getClaim().getCount(), job.getClaim().isRecoveryLimitReached());
    }
}
