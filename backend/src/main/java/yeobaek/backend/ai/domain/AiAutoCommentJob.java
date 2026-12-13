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
import yeobaek.backend.book.domain.vo.PassageRange;

/**
 * AI 참여자가 본문 범위 하나에 자동 댓글을 남기는 작업.
 * 범위를 문단 sequence로 저장해 구간 정책이 바뀌어도 기존 작업과의 겹침을 판단할 수 있다.
 */
@Entity
@Table(name = "ai_auto_comment_jobs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiAutoCommentJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "ai_participant_id", nullable = false, updatable = false)
    private Long aiParticipantId;

    @Column(name = "from_passage_sequence", nullable = false, updatable = false)
    private int fromPassageSequence;

    @Column(name = "to_passage_sequence", nullable = false, updatable = false)
    private int toPassageSequence;

    @Column(name = "comment_id", unique = true)
    private Long commentId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16)
    private Status status;

    public AiAutoCommentJob(Long aiParticipantId, PassageRange range) {
        if (aiParticipantId == null || range == null) {
            throw new IllegalArgumentException("자동 댓글 작업에 AI 참여자와 본문 범위가 필요합니다.");
        }
        this.aiParticipantId = aiParticipantId;
        this.fromPassageSequence = range.from();
        this.toPassageSequence = range.to();
        this.status = Status.PENDING;
    }

    public void startProcessing() {
        if (status != Status.PENDING) {
            throw new IllegalStateException("대기 중인 자동 댓글 작업만 처리할 수 있습니다.");
        }
        status = Status.PROCESSING;
    }

    public PassageRange range() {
        return new PassageRange(fromPassageSequence, toPassageSequence);
    }

    public enum Status {
        PENDING,
        PROCESSING,
        SUCCEEDED,
        FAILED,
        CANCELLED
    }
}
