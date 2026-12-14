CREATE TABLE club_progress_changes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    club_member_id BIGINT NOT NULL,
    passage_sequence INT NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    failed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY ix_club_progress_changes_queue (failed_at, id),
    CONSTRAINT fk_club_progress_changes_member FOREIGN KEY (club_member_id)
        REFERENCES club_members (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_participant_invitations (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ai_participant_id BIGINT NOT NULL,
    invited_at DATETIME(6) NOT NULL,
    failed_at DATETIME(6) NULL,
    PRIMARY KEY (id),
    KEY ix_ai_participant_invitations_queue (failed_at, id),
    CONSTRAINT fk_ai_participant_invitations_participant FOREIGN KEY (ai_participant_id)
        REFERENCES ai_participants (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_auto_comment_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ai_participant_id BIGINT NOT NULL,
    from_passage_sequence INT NOT NULL,
    to_passage_sequence INT NOT NULL,
    comment_id BIGINT NULL,
    status VARCHAR(16) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_auto_comment_jobs_comment (comment_id),
    KEY ix_ai_auto_comment_jobs_pending (status, id),
    KEY ix_ai_auto_comment_jobs_range (ai_participant_id, from_passage_sequence, to_passage_sequence),
    CONSTRAINT fk_ai_auto_comment_jobs_participant FOREIGN KEY (ai_participant_id) REFERENCES ai_participants (id),
    CONSTRAINT fk_ai_auto_comment_jobs_comment FOREIGN KEY (comment_id) REFERENCES comments (id) ON DELETE SET NULL,
    CONSTRAINT ck_ai_auto_comment_jobs_range CHECK (from_passage_sequence >= 1
        AND to_passage_sequence >= from_passage_sequence),
    CONSTRAINT ck_ai_auto_comment_jobs_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
