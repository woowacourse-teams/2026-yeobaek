package yeobaek.backend.ai.repository;

import java.time.LocalDateTime;
import java.util.List;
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

    // 기간을 걸쳐 시작 전에 열린 행과 아직 닫히지 않은 행도 함께 읽는다.
    @Query("""
            select opening from AiProviderCircuitOpening opening
            where opening.openedAt < :to
              and (opening.closedAt is null or opening.closedAt > :from or opening.openedAt >= :from)
            """)
    List<AiProviderCircuitOpening> findOverlapping(@Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    List<AiProviderCircuitOpening> findByClosedAtIsNull();
}
