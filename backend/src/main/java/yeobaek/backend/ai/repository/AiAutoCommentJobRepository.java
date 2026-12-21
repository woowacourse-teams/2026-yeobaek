package yeobaek.backend.ai.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiGenerationSource;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiUnusableOutputs;

public interface AiAutoCommentJobRepository extends JpaRepository<AiAutoCommentJob, Long> {

    @Query(value = """
            SELECT * FROM ai_auto_comment_jobs WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY next_attempt_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiAutoCommentJob> findNextPendingForUpdate(@Param("now") LocalDateTime now);

    @Query(value = """
            SELECT * FROM ai_auto_comment_jobs WHERE status = 'PROCESSING' AND lease_until <= :now
            ORDER BY lease_until, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiAutoCommentJob> findNextExpiredForUpdate(@Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from AiAutoCommentJob job where job.id = :jobId")
    Optional<AiAutoCommentJob> findByIdForUpdate(@Param("jobId") Long jobId);

    List<AiAutoCommentJob> findAllByStatusOrderByIdAsc(AiAutoCommentJob.Status status);

    long countByStatus(AiAutoCommentJob.Status status);

    @Query(value = "SELECT status FROM ai_auto_comment_jobs WHERE id = :jobId FOR UPDATE", nativeQuery = true)
    Optional<String> findStatusForUpdate(@Param("jobId") Long jobId);

    @Query("select job.status from AiAutoCommentJob job where job.id = :jobId")
    Optional<AiAutoCommentJob.Status> findStatusById(@Param("jobId") Long jobId);

    List<AiAutoCommentJob> findAllByAiParticipantId(Long aiParticipantId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job
            set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.CANCELLED
            where job.aiParticipantId = :participantId
                and job.status in (yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.FAILED)
            """)
    int cancelForParticipant(@Param("participantId") Long participantId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job
            set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.SUCCEEDED, job.commentId = :commentId,
                job.generationSource = :source, job.generationModel = :model
            where job.id = :jobId
                and job.status in (yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.FAILED,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.REJECTED)
            """)
    int succeed(@Param("jobId") Long jobId, @Param("commentId") Long commentId,
                @Param("source") AiGenerationSource source, @Param("model") String model);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job
            set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.CANCELLED
            where job.id = :jobId
                and job.status in (yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.FAILED)
            """)
    int cancelUnpublished(@Param("jobId") Long jobId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.FAILED
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING
                and job.claim.count = :claimCount
            """)
    int fail(@Param("jobId") Long jobId, @Param("claimCount") int claimCount);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.REJECTED
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING
                and job.claim.count = :claimCount
            """)
    int reject(@Param("jobId") Long jobId, @Param("claimCount") int claimCount);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job
            set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PENDING,
                job.nextAttemptAt = :nextAttemptAt, job.consecutiveFailures = job.consecutiveFailures + 1,
                job.unusableOutputs = :unusableOutputs
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING
                and job.claim.count = :claimCount
            """)
    int scheduleRetry(@Param("jobId") Long jobId, @Param("claimCount") int claimCount,
                      @Param("nextAttemptAt") LocalDateTime nextAttemptAt,
                      @Param("unusableOutputs") AiUnusableOutputs unusableOutputs);
}
