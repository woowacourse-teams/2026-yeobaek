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

    @Query("select distinct a.persona.id from AiParticipant a")
    List<Long> findInvitedPersonaIds();

    boolean existsByPersonaId(Long personaId);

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

    Optional<AiParticipant> findByClubIdAndPersonaId(Long clubId, Long personaId);
}
