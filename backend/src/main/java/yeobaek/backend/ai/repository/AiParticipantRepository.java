package yeobaek.backend.ai.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.ai.domain.AiParticipant;

public interface AiParticipantRepository extends JpaRepository<AiParticipant, Long> {

    @Query("select a from AiParticipant a join fetch a.persona where a.club.id = :clubId and a.participating = true order by a.id")
    List<AiParticipant> findParticipantsByClubId(@Param("clubId") Long clubId);

    @Query("select a from AiParticipant a where a.id = :id and a.participating = true")
    Optional<AiParticipant> findParticipantById(@Param("id") Long id);

    boolean existsByClubIdAndParticipatingTrue(Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AiParticipant a where a.club.id = :clubId and a.participating = true order by a.id")
    List<AiParticipant> findParticipantsByClubIdForUpdate(@Param("clubId") Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AiParticipant a where a.id = :id and a.participating = true")
    Optional<AiParticipant> findParticipantByIdForUpdate(@Param("id") Long id);

    // 행이 없을 때 잠금 조회는 인덱스 구간을 잠가 동시 초대끼리 교착될 수 있으므로, 잠그지 않고 id만 읽는다.
    @Query("select max(a.id) from AiParticipant a where a.club.id = :clubId and a.persona.id = :personaId")
    Optional<Long> findLatestIdByClubIdAndPersonaId(@Param("clubId") Long clubId, @Param("personaId") Long personaId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from AiParticipant a where a.id = :id")
    Optional<AiParticipant> findByIdForUpdate(@Param("id") Long id);
}
