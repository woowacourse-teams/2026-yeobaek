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
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.domain.AiUnusableOutputs;

public interface AiReplyJobRepository extends JpaRepository<AiReplyJob, Long> {

    @Query(value = """
            SELECT * FROM ai_reply_jobs WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY next_attempt_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiReplyJob> findNextPendingForUpdate(@Param("now") LocalDateTime now);

    @Query(value = """
            SELECT * FROM ai_reply_jobs WHERE status = 'PROCESSING' AND lease_until <= :now
            ORDER BY lease_until, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiReplyJob> findNextExpiredForUpdate(@Param("now") LocalDateTime now);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from AiReplyJob job where job.id = :jobId")
    Optional<AiReplyJob> findByIdForUpdate(@Param("jobId") Long jobId);

    List<AiReplyJob> findAllByStatusOrderByIdAsc(AiReplyJob.Status status);

    long countByStatus(AiReplyJob.Status status);

    @Query(value = "SELECT status FROM ai_reply_jobs WHERE id = :jobId FOR UPDATE", nativeQuery = true)
    Optional<String> findStatusForUpdate(@Param("jobId") Long jobId);

    @Query("select job.status from AiReplyJob job where job.id = :jobId")
    Optional<AiReplyJob.Status> findStatusById(@Param("jobId") Long jobId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.CANCELLED
            where job.questionCommentId = :questionId
                and job.status in (yeobaek.backend.ai.domain.AiReplyJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.FAILED)
            """)
    int cancelForQuestion(@Param("questionId") Long questionId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.CANCELLED
            where job.aiParticipantId = :participantId
                and job.status in (yeobaek.backend.ai.domain.AiReplyJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.FAILED)
            """)
    int cancelForParticipant(@Param("participantId") Long participantId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job
            set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.SUCCEEDED, job.replyCommentId = :replyId,
                job.generationSource = :source, job.generationModel = :model
            where job.id = :jobId
                and job.status in (yeobaek.backend.ai.domain.AiReplyJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.FAILED,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.REJECTED)
            """)
    int succeed(@Param("jobId") Long jobId, @Param("replyId") Long replyId,
                @Param("source") AiGenerationSource source, @Param("model") String model);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.CANCELLED
            where job.id = :jobId
                and job.status in (yeobaek.backend.ai.domain.AiReplyJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING,
                                   yeobaek.backend.ai.domain.AiReplyJob$Status.FAILED)
            """)
    int cancelUnpublished(@Param("jobId") Long jobId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.FAILED
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING
                and job.claim.count = :claimCount
            """)
    int fail(@Param("jobId") Long jobId, @Param("claimCount") int claimCount);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.REJECTED
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING
                and job.claim.count = :claimCount
            """)
    int reject(@Param("jobId") Long jobId, @Param("claimCount") int claimCount);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiReplyJob job
            set job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.PENDING,
                job.nextAttemptAt = :nextAttemptAt, job.consecutiveFailures = job.consecutiveFailures + 1,
                job.unusableOutputs = :unusableOutputs
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiReplyJob$Status.PROCESSING
                and job.claim.count = :claimCount
            """)
    int scheduleRetry(@Param("jobId") Long jobId, @Param("claimCount") int claimCount,
                      @Param("nextAttemptAt") LocalDateTime nextAttemptAt,
                      @Param("unusableOutputs") AiUnusableOutputs unusableOutputs);

    List<AiReplyJob> findAllByQuestionCommentIdIn(List<Long> questionCommentIds);

    @Query("""
            select new yeobaek.backend.ai.repository.AiReplyLookup(job.status, job.replyCommentId, question.id)
            from AiReplyJob job
            left join Comment question on question.id = job.questionCommentId
            where job.clubId = :clubId and job.questionCommentId = :questionId
              and not exists (
                  select mb.id from MemberBlock mb
                  where mb.blocker.id = :memberId and mb.blocked.id = job.questionWriterId
              )
            """)
    Optional<AiReplyLookup> findReply(@Param("clubId") Long clubId, @Param("questionId") Long questionId,
                                    @Param("memberId") Long memberId);
}
