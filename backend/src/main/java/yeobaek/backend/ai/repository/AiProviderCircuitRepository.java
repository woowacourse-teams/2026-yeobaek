package yeobaek.backend.ai.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuit;

public interface AiProviderCircuitRepository extends JpaRepository<AiProviderCircuit, AiProvider> {

    // 행이 없으면 실패한 적 없는 제공자다. 미리 넣어 둔 데이터에 기대지 않도록 첫 실패를 기록할 때 만든다.
    // 동시에 만들어도 하나만 남고, IGNORE와 달리 키 중복 외의 오류는 그대로 드러난다.
    @Modifying(flushAutomatically = true)
    @Query(value = """
            INSERT INTO ai_provider_circuits (provider) VALUES (:provider)
            ON DUPLICATE KEY UPDATE provider = provider
            """, nativeQuery = true)
    void insertIfAbsent(@Param("provider") String provider);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select circuit from AiProviderCircuit circuit where circuit.provider = :provider")
    Optional<AiProviderCircuit> findByIdForUpdate(@Param("provider") AiProvider provider);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update AiProviderCircuit circuit set circuit.consecutiveFailures = 0
            where circuit.provider = :provider and circuit.openedAt is null and circuit.consecutiveFailures > 0
            """)
    int resetFailures(@Param("provider") AiProvider provider);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update AiProviderCircuit circuit
            set circuit.openedAt = null, circuit.nextProbeAt = null,
                circuit.consecutiveFailures = 0, circuit.probeFailures = 0
            where circuit.provider = :provider and circuit.openedAt is not null
            """)
    int close(@Param("provider") AiProvider provider);

    // 여러 서버가 같은 제공자에 시험 요청을 겹쳐 보내지 않도록, 다음 시험 시각을 먼저 바꾼 서버만 보낸다.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update AiProviderCircuit circuit set circuit.nextProbeAt = :leaseUntil
            where circuit.provider = :provider and circuit.openedAt is not null and circuit.nextProbeAt <= :now
            """)
    int claimProbe(@Param("provider") AiProvider provider, @Param("now") LocalDateTime now,
                   @Param("leaseUntil") LocalDateTime leaseUntil);
}
