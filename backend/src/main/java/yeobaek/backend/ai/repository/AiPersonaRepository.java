package yeobaek.backend.ai.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import yeobaek.backend.ai.domain.AiPersona;

public interface AiPersonaRepository extends JpaRepository<AiPersona, Long> {
}
