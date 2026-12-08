package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "ai_reply_jobs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiReplyJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "club_id", nullable = false, updatable = false)
    private Long clubId;

    // The original question ID remains available after the comment is deleted.
    @Column(name = "question_comment_id", nullable = false, updatable = false, unique = true)
    private Long questionCommentId;

    @Column(name = "question_writer_id", nullable = false, updatable = false)
    private Long questionWriterId;

    @Column(name = "ai_participant_id", nullable = false, updatable = false)
    private Long aiParticipantId;

    @Column(name = "reply_comment_id", unique = true)
    private Long replyCommentId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private Status status;

    public AiReplyJob(Long clubId, Long questionCommentId, Long questionWriterId, Long aiParticipantId) {
        this.clubId = clubId;
        this.questionCommentId = questionCommentId;
        this.questionWriterId = questionWriterId;
        this.aiParticipantId = aiParticipantId;
        this.status = Status.PENDING;
    }

    public void startProcessing() {
        if (status != Status.PENDING) {
            throw new IllegalStateException("대기 중인 AI 답변 작업만 처리할 수 있습니다.");
        }

        status = Status.PROCESSING;
    }

    public enum Status {
        PENDING,
        PROCESSING,
        SUCCEEDED,
        FAILED,
        CANCELLED
    }
}
