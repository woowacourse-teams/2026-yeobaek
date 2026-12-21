ALTER TABLE ai_reply_jobs
    ADD COLUMN next_attempt_at DATETIME(6) NULL,
    ADD COLUMN first_attempted_at DATETIME(6) NULL,
    ADD COLUMN consecutive_failures INT NOT NULL DEFAULT 0,
    DROP INDEX ix_ai_reply_jobs_pending,
    ADD KEY ix_ai_reply_jobs_pending (status, next_attempt_at, id);

UPDATE ai_reply_jobs SET next_attempt_at = CURRENT_TIMESTAMP(6);

ALTER TABLE ai_reply_jobs MODIFY COLUMN next_attempt_at DATETIME(6) NOT NULL;
