package yeobaek.backend.ai.repository;

import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiUnusableOutput;

public interface AiUnusableOutputRepository extends JpaRepository<AiUnusableOutput, Long> {

    List<AiUnusableOutput> findByReplyJobIdOrderByIdAsc(Long replyJobId);

    List<AiUnusableOutput> findByAutoCommentJobIdOrderByIdAsc(Long autoCommentJobId);

    @Modifying
    @Query("delete from AiUnusableOutput output where output.createdAt < :before")
    int deleteCreatedBefore(@Param("before") LocalDateTime before);
}
