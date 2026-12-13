package yeobaek.backend.ai.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiAutoCommentJob;

public interface AiAutoCommentJobRepository extends JpaRepository<AiAutoCommentJob, Long> {

    @Query(value = """
            SELECT * FROM ai_auto_comment_jobs WHERE status = 'PENDING'
            ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiAutoCommentJob> findNextPendingForUpdate();

    @Query(value = "SELECT status FROM ai_auto_comment_jobs WHERE id = :jobId FOR UPDATE", nativeQuery = true)
    Optional<String> findStatusForUpdate(@Param("jobId") Long jobId);

    // 상태와 관계없이 한 번 계획한 범위는 다시 만들지 않는다. 실패한 범위의 재시도는 별도 정책으로 다룬다.
    @Query("""
            select count(job) > 0 from AiAutoCommentJob job
            where job.aiParticipantId = :participantId
              and job.fromPassageSequence <= :toSequence
              and job.toPassageSequence >= :fromSequence
            """)
    boolean existsOverlapping(@Param("participantId") Long participantId,
                              @Param("fromSequence") int fromSequence,
                              @Param("toSequence") int toSequence);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job
            set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.CANCELLED
            where job.aiParticipantId = :participantId
                and job.status in (yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PENDING,
                                   yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING)
            """)
    int cancelForParticipant(@Param("participantId") Long participantId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job
            set job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.SUCCEEDED, job.commentId = :commentId
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING
            """)
    int succeed(@Param("jobId") Long jobId, @Param("commentId") Long commentId);

    @Modifying(flushAutomatically = true)
    @Query("""
            update AiAutoCommentJob job set job.status = :status
            where job.id = :jobId and job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING
            """)
    int finishProcessing(@Param("jobId") Long jobId, @Param("status") AiAutoCommentJob.Status status);
}
