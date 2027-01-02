package yeobaek.backend.ai.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiPersona;

public interface AiPersonaRepository extends JpaRepository<AiPersona, Long> {

    @Modifying
    @Query(value = """
            DELETE FROM ai_personas WHERE id = :id
            AND NOT EXISTS (SELECT 1 FROM ai_participants WHERE persona_id = :id)
            """, nativeQuery = true)
    int deleteIfNeverInvited(@Param("id") Long id);
}
