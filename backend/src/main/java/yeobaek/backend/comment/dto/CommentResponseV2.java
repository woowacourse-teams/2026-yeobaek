package yeobaek.backend.comment.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.comment.domain.Comment;

public record CommentResponseV2(
        @Schema(description = "댓글 ID") Long commentId,
        @Schema(description = "작성자 회원 ID. AI 댓글이면 null", nullable = true) Long memberId,
        @Schema(description = "회원 닉네임 또는 AI 페르소나 이름") String nickname,
        @Schema(description = "내용") String content,
        @Schema(description = "작성일") LocalDateTime createdAt,
        @Schema(description = "수정일 (수정된 적 없으면 null)", nullable = true) LocalDateTime updatedAt,
        @Schema(description = "요청자 본인 작성 여부") boolean mine,
        @Schema(description = "댓글 좋아요 총개수") long likeCount,
        @Schema(description = "요청 회원의 좋아요 여부") boolean likedByMe,
        @Schema(description = "작성자 유형", allowableValues = {"MEMBER", "AI"}) String writerType,
        @Schema(description = "AI 작성자의 모임 참여 ID. 회원 댓글이면 null", nullable = true) Long aiParticipantId,
        @Schema(description = "AI 작성자의 프로필 이미지 URL. 회원 댓글이면 null", nullable = true) String profileImageUrl,
        @Schema(description = "질문 대상 AI 참여자 ID. 일반 댓글과 AI 답변이면 null", nullable = true)
        Long questionTargetAiParticipantId,
        @Schema(description = "질문 대상 페르소나 이름", nullable = true) String questionTargetName,
        @Schema(description = "AI 답변 상태. PENDING이면 이 댓글 ID로 답변을 기다릴 수 있다. "
                + "FAILED는 생성에 실패했지만 나중에 답변이 달릴 수 있다. REJECTED는 외부 AI가 정책 위반으로 거절했고 "
                + "다시 시도하지 않지만, 같은 질문의 다른 처리가 성공하면 답변이 게시될 수 있다. "
                + "연결된 작업이 없으면 null", nullable = true)
        AiReplyStatus aiReplyStatus
) {

    public CommentResponseV2(Long commentId, Long memberId, String nickname, String content,
                             LocalDateTime createdAt, LocalDateTime updatedAt, boolean mine,
                             long likeCount, boolean likedByMe) {
        this(commentId, memberId, nickname, content, createdAt, updatedAt, mine, likeCount, likedByMe,
                "MEMBER", null, null, null, null, null);
    }

    public static CommentResponseV2 of(Comment comment, Long requesterId, long likeCount, boolean likedByMe,
                                       AiReplyStatus aiReplyStatus) {
        boolean aiComment = comment.isAiComment();
        Long writerId = aiComment ? null : comment.getWriter().getId();
        AiParticipant participant = comment.getAiParticipant();
        AiParticipant target = comment.getQuestionTargetAiParticipant();

        return new CommentResponseV2(comment.getId(), writerId,
                aiComment ? participant.getPersona().getName() : comment.getWriter().getNickname(),
                comment.getContent(), comment.getCreatedAt(), comment.getUpdatedAt(), comment.isWrittenBy(requesterId),
                likeCount, likedByMe, aiComment ? "AI" : "MEMBER",
                participant == null ? null : participant.getId(),
                participant == null ? null : participant.getPersona().getProfileImageKey(),
                target == null ? null : target.getId(), target == null ? null : target.getPersona().getName(),
                aiReplyStatus);
    }

    public CommentResponseV2 withProfileImageUrl(String url) {
        return new CommentResponseV2(commentId, memberId, nickname, content, createdAt, updatedAt, mine,
                likeCount, likedByMe, writerType, aiParticipantId, url, questionTargetAiParticipantId,
                questionTargetName, aiReplyStatus);
    }

    public enum AiReplyStatus {
        PENDING,
        SUCCEEDED,
        FAILED,
        REJECTED,
        CANCELLED;

        public static AiReplyStatus from(AiReplyJob job) {
            return switch (job.getStatus()) {
                case PENDING, PROCESSING -> PENDING;
                case SUCCEEDED -> job.getReplyCommentId() == null ? CANCELLED : SUCCEEDED;
                case FAILED -> FAILED;
                case REJECTED -> REJECTED;
                case CANCELLED -> CANCELLED;
            };
        }
    }
}
