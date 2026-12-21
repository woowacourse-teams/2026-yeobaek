CREATE TABLE ai_unusable_outputs (
    id BIGINT NOT NULL AUTO_INCREMENT,
    reply_job_id BIGINT NULL,
    auto_comment_job_id BIGINT NULL,
    provider VARCHAR(16) NOT NULL,
    model VARCHAR(64) NULL,
    reason VARCHAR(255) NOT NULL,
    output TEXT NOT NULL,
    created_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY ix_ai_unusable_outputs_reply_job (reply_job_id, id),
    KEY ix_ai_unusable_outputs_auto_comment_job (auto_comment_job_id, id),
    KEY ix_ai_unusable_outputs_created (created_at),
    CONSTRAINT fk_ai_unusable_outputs_reply_job FOREIGN KEY (reply_job_id)
        REFERENCES ai_reply_jobs (id) ON DELETE CASCADE,
    CONSTRAINT fk_ai_unusable_outputs_auto_comment_job FOREIGN KEY (auto_comment_job_id)
        REFERENCES ai_auto_comment_jobs (id) ON DELETE CASCADE,
    CONSTRAINT ck_ai_unusable_outputs_job CHECK ((reply_job_id IS NULL) <> (auto_comment_job_id IS NULL))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
