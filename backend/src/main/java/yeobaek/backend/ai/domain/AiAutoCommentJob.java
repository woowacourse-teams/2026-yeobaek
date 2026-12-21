package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import yeobaek.backend.book.domain.vo.PassageRange;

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

    @Column(name = "next_attempt_at", nullable = false)
    private LocalDateTime nextAttemptAt;

    @Column(name = "first_attempted_at")
    private LocalDateTime firstAttemptedAt;

    @Column(name = "consecutive_failures", nullable = false)
    private int consecutiveFailures;

    @Convert(converter = AiUnusableOutputsConverter.class)
    @Column(name = "unusable_outputs", nullable = false, length = 128)
    private AiUnusableOutputs unusableOutputs = AiUnusableOutputs.NONE;

    // 댓글이 아니라 작업에 남긴다. 어느 제공자가 만들었는지는 운영 분석용이라 댓글 조회와 무관하다.
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "generation_source", length = 16)
    private AiGenerationSource generationSource;

    @Column(name = "generation_model", length = 64)
    private String generationModel;

    @Embedded
    private AiJobClaim claim;

    public AiAutoCommentJob(Long aiParticipantId, PassageRange range, LocalDateTime createdAt) {
        if (aiParticipantId == null || range == null || createdAt == null) {
            throw new IllegalArgumentException("자동 댓글 작업에 AI 참여자와 본문 범위, 생성 시각이 필요합니다.");
        }
        this.aiParticipantId = aiParticipantId;
        this.fromPassageSequence = range.from();
        this.toPassageSequence = range.to();
        this.status = Status.PENDING;
        this.nextAttemptAt = createdAt;
        this.claim = AiJobClaim.unclaimed();
    }

    public AiGenerationAttempts startProcessing(LocalDateTime startedAt) {
        if (status != Status.PENDING) {
            throw new IllegalStateException("대기 중인 자동 댓글 작업만 처리할 수 있습니다.");
        }
        status = Status.PROCESSING;
        if (firstAttemptedAt == null) {
            firstAttemptedAt = startedAt;
        }
        claim = claim.claim(startedAt);
        return attempts();
    }

    private boolean isLeaseExpiredAt(LocalDateTime at) {
        return status == Status.PROCESSING && claim.isExpiredAt(at);
    }

    // 멈춘 처리는 요청이 외부 AI에 전달됐는지 알 수 없으므로, 응답을 받지 못한 실패와 같은 규칙으로 다시 시도한다.
    public Optional<AiGenerationAttempts> recover(LocalDateTime recoveredAt) {
        if (!isLeaseExpiredAt(recoveredAt)) {
            throw new IllegalStateException("처리 기한이 지난 작업만 복구할 수 있습니다.");
        }
        consecutiveFailures++;
        if (!claim.canRecover() || attempts().isRetryPeriodOverAt(recoveredAt)) {
            status = Status.FAILED;
            return Optional.empty();
        }
        claim = claim.recover(recoveredAt);
        return Optional.of(attempts());
    }

    public void reopen(LocalDateTime reopenedAt) {
        if (status != Status.FAILED) {
            throw new IllegalStateException("실패한 자동 댓글 작업만 다시 처리할 수 있습니다.");
        }
        status = Status.PENDING;
        nextAttemptAt = reopenedAt;
        firstAttemptedAt = reopenedAt;
        consecutiveFailures = 0;
        unusableOutputs = AiUnusableOutputs.NONE;
        claim = claim.reopen();
    }

    public boolean isFailed() {
        return status == Status.FAILED;
    }

    private AiGenerationAttempts attempts() {
        return new AiGenerationAttempts(firstAttemptedAt, consecutiveFailures, unusableOutputs);
    }

    public PassageRange range() {
        return new PassageRange(fromPassageSequence, toPassageSequence);
    }

    public boolean isRangeCovered() {
        return switch (status) {
            // 실패한 범위에 다시 작업을 만들면 재시도가 되고, 거절한 범위에는 같은 거절이 반복되므로 다룬 것으로 본다.
            case PENDING, PROCESSING, FAILED, REJECTED -> true;
            // 추방하며 댓글을 지우면 FK가 comment_id를 비운다. 그 범위에는 재초대 후 다시 댓글을 달 수 있어야 한다.
            case SUCCEEDED -> commentId != null;
            case CANCELLED -> false;
        };
    }

    public enum Status {
        PENDING,
        PROCESSING,
        SUCCEEDED,
        FAILED,
        REJECTED,
        CANCELLED
    }
}
