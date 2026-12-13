package yeobaek.backend.ai.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import yeobaek.backend.ai.domain.AiAutoCommentPlanRequest;

public interface AiAutoCommentPlanRequestRepository extends JpaRepository<AiAutoCommentPlanRequest, Long> {

    @Query(value = """
            SELECT * FROM ai_auto_comment_plan_requests
            ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiAutoCommentPlanRequest> findNextForUpdate();
}
