CREATE TABLE ai_personas (
    id BIGINT NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    profile_image_key VARCHAR(255) NOT NULL,
    instructions TEXT NOT NULL,
    PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE ai_participants (
    id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    persona_id BIGINT NOT NULL,
    active BIT(1) NOT NULL,
    active_guard TINYINT GENERATED ALWAYS AS (IF(active, 1, NULL)) STORED,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_participants_active (club_id, persona_id, active_guard),
    CONSTRAINT fk_ai_participants_club FOREIGN KEY (club_id) REFERENCES clubs (id),
    CONSTRAINT fk_ai_participants_persona FOREIGN KEY (persona_id) REFERENCES ai_personas (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

ALTER TABLE comments
    MODIFY writer_id BIGINT NULL,
    ADD COLUMN ai_participant_id BIGINT NULL,
    ADD COLUMN question_target_ai_participant_id BIGINT NULL,
    ADD CONSTRAINT fk_comments_ai_writer FOREIGN KEY (ai_participant_id) REFERENCES ai_participants (id),
    ADD CONSTRAINT fk_comments_ai_target FOREIGN KEY (question_target_ai_participant_id) REFERENCES ai_participants (id),
    ADD CONSTRAINT ck_comments_single_writer CHECK ((writer_id IS NULL) <> (ai_participant_id IS NULL)),
    ADD CONSTRAINT ck_comments_question_writer CHECK (question_target_ai_participant_id IS NULL OR writer_id IS NOT NULL);

CREATE TABLE ai_reply_jobs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    club_id BIGINT NOT NULL,
    -- Keep the original ID when the user deletes the question.
    question_comment_id BIGINT NOT NULL,
    question_writer_id BIGINT NOT NULL,
    ai_participant_id BIGINT NOT NULL,
    reply_comment_id BIGINT NULL,
    status VARCHAR(16) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_reply_jobs_question (question_comment_id),
    UNIQUE KEY uk_ai_reply_jobs_reply (reply_comment_id),
    KEY ix_ai_reply_jobs_pending (status, id),
    KEY ix_ai_reply_jobs_participant (ai_participant_id, status),
    CONSTRAINT fk_ai_reply_jobs_club FOREIGN KEY (club_id) REFERENCES clubs (id),
    CONSTRAINT fk_ai_reply_jobs_participant FOREIGN KEY (ai_participant_id) REFERENCES ai_participants (id),
    CONSTRAINT fk_ai_reply_jobs_reply FOREIGN KEY (reply_comment_id) REFERENCES comments (id) ON DELETE SET NULL,
    CONSTRAINT ck_ai_reply_jobs_status CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
