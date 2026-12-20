package yeobaek.backend.ai.repository;

import java.time.LocalDateTime;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuitOpening;

public interface AiProviderCircuitOpeningRepository extends JpaRepository<AiProviderCircuitOpening, Long> {

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update AiProviderCircuitOpening opening set opening.closedAt = :closedAt
            where opening.provider = :provider and opening.closedAt is null
            """)
    int closeOpen(@Param("provider") AiProvider provider, @Param("closedAt") LocalDateTime closedAt);
}
