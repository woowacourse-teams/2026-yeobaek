package yeobaek.backend.ai.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

// 모델 출력은 매번 달라 다시 호출해도 같은 실패가 재현되지 않으므로, 실패한 출력을 그대로 남긴다.
@Entity
@Table(name = "ai_unusable_outputs")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiUnusableOutput {

    private static final int REASON_LENGTH = 255;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "reply_job_id", updatable = false)
    private Long replyJobId;

    @Column(name = "auto_comment_job_id", updatable = false)
    private Long autoCommentJobId;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 16, updatable = false)
    private AiProvider provider;

    @Column(length = 64, updatable = false)
    private String model;

    @Column(nullable = false, length = REASON_LENGTH, updatable = false)
    private String reason;

    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String output;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private AiUnusableOutput(Long replyJobId, Long autoCommentJobId, AiProvider provider, String model,
                             String reason, String output, LocalDateTime createdAt) {
        this.replyJobId = replyJobId;
        this.autoCommentJobId = autoCommentJobId;
        this.provider = provider;
        this.model = model;
        this.reason = reason.length() > REASON_LENGTH ? reason.substring(0, REASON_LENGTH) : reason;
        this.output = output == null ? "" : output;
        this.createdAt = createdAt;
    }

    public static AiUnusableOutput ofReplyJob(Long jobId, AiProvider provider, String model, String reason,
                                              String output, LocalDateTime createdAt) {
        return new AiUnusableOutput(jobId, null, provider, model, reason, output, createdAt);
    }

    public static AiUnusableOutput ofAutoCommentJob(Long jobId, AiProvider provider, String model, String reason,
                                                    String output, LocalDateTime createdAt) {
        return new AiUnusableOutput(null, jobId, provider, model, reason, output, createdAt);
    }
}
