package yeobaek.backend.club.repository;

import java.time.LocalDateTime;
import java.util.Optional;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import yeobaek.backend.club.domain.ClubProgressChange;

public interface ClubProgressChangeRepository extends Repository<ClubProgressChange, Long> {

    // 회원 본인의 행만 갱신하므로 다른 회원의 진도 갱신과 잠금이 겹치지 않는다.
    @Modifying
    @Query(value = """
            INSERT INTO club_progress_changes (club_member_id, passage_sequence, changed_at, pending)
            VALUES (:clubMemberId, :passageSequence, :changedAt, TRUE) AS changed
            ON DUPLICATE KEY UPDATE passage_sequence = changed.passage_sequence,
                                    changed_at = changed.changed_at,
                                    pending = TRUE
            """, nativeQuery = true)
    void record(@Param("clubMemberId") Long clubMemberId, @Param("passageSequence") int passageSequence,
                @Param("changedAt") LocalDateTime changedAt);

    @Query(value = """
            SELECT * FROM club_progress_changes WHERE pending = TRUE
            ORDER BY changed_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
            """, nativeQuery = true)
    Optional<ClubProgressChange> findNextPendingForUpdate();

    Optional<ClubProgressChange> findByClubMemberId(Long clubMemberId);
}
