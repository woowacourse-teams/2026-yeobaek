ALTER TABLE ai_reply_jobs
    ADD COLUMN next_attempt_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    ADD COLUMN first_attempted_at DATETIME(6) NULL,
    ADD COLUMN consecutive_failures INT NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_ai_reply_jobs_consecutive_failures CHECK (consecutive_failures >= 0),
    DROP INDEX ix_ai_reply_jobs_pending,
    ADD KEY ix_ai_reply_jobs_pending (status, next_attempt_at, id);

-- The default only fills existing rows; new jobs get the time from the application.
ALTER TABLE ai_reply_jobs ALTER COLUMN next_attempt_at DROP DEFAULT;
