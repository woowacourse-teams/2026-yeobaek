package yeobaek.backend.ai.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.book.domain.vo.PassageRange;

public interface AiAutoCommentJobRepository extends JpaRepository<AiAutoCommentJob, Long> {

    @Query(value = """
            SELECT * FROM ai_auto_comment_jobs WHERE status = 'PENDING'
            ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiAutoCommentJob> findNextPendingForUpdate();

    @Query(value = "SELECT status FROM ai_auto_comment_jobs WHERE id = :jobId FOR UPDATE", nativeQuery = true)
    Optional<String> findStatusForUpdate(@Param("jobId") Long jobId);

    // 같은 AI가 같은 구간에 자동 댓글을 다시 달지 않도록, 새 작업과 겹치면 안 되는 기존 작업의 범위를 조회한다.
    // 추방으로 취소된 범위와 추방 시 댓글을 지워 comment_id가 비워진 완료 범위는 재초대 후 다시 댓글을 달 수 있게 뺀다.
    // 실패한 범위는 재시도하지 않도록 포함한다.
    @Query("""
            select new yeobaek.backend.book.domain.vo.PassageRange(job.fromPassageSequence, job.toPassageSequence)
            from AiAutoCommentJob job
            where job.aiParticipantId = :participantId
                and (job.status in (yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PENDING,
                                    yeobaek.backend.ai.domain.AiAutoCommentJob$Status.PROCESSING,
                                    yeobaek.backend.ai.domain.AiAutoCommentJob$Status.FAILED)
                    or (job.status = yeobaek.backend.ai.domain.AiAutoCommentJob$Status.SUCCEEDED
                        and job.commentId is not null))
            """)
    List<PassageRange> findOccupiedRangesByParticipantId(@Param("participantId") Long participantId);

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
