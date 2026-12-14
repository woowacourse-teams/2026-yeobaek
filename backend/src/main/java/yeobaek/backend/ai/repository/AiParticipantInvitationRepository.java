package yeobaek.backend.ai.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiParticipantInvitation;

public interface AiParticipantInvitationRepository extends Repository<AiParticipantInvitation, Long> {

    AiParticipantInvitation save(AiParticipantInvitation invitation);

    @Query(value = """
            SELECT * FROM ai_participant_invitations WHERE failed_at IS NULL
            ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<AiParticipantInvitation> findOldestUnfailedForUpdate();

    void delete(AiParticipantInvitation invitation);

    @Modifying
    @Query(value = "UPDATE ai_participant_invitations SET failed_at = :failedAt WHERE id = :id", nativeQuery = true)
    void markFailed(@Param("id") Long id, @Param("failedAt") LocalDateTime failedAt);
}
