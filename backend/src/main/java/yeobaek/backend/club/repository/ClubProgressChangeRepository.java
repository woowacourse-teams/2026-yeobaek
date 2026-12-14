package yeobaek.backend.club.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.club.domain.ClubProgressChange;

public interface ClubProgressChangeRepository extends Repository<ClubProgressChange, Long> {

    @Modifying
    @Query(value = """
            INSERT INTO club_progress_changes (club_member_id, passage_sequence, changed_at)
            VALUES (:clubMemberId, :passageSequence, :changedAt)
            """, nativeQuery = true)
    void record(@Param("clubMemberId") Long clubMemberId, @Param("passageSequence") int passageSequence,
                @Param("changedAt") LocalDateTime changedAt);

    @Query(value = """
            SELECT * FROM club_progress_changes WHERE failed_at IS NULL
            ORDER BY id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<ClubProgressChange> findOldestUnfailedForUpdate();

    void delete(ClubProgressChange change);

    @Modifying
    @Query(value = "UPDATE club_progress_changes SET failed_at = :failedAt WHERE id = :id", nativeQuery = true)
    void markFailed(@Param("id") Long id, @Param("failedAt") LocalDateTime failedAt);
}
