ALTER TABLE ai_reply_jobs
    DROP CHECK ck_ai_reply_jobs_status,
    ADD CONSTRAINT ck_ai_reply_jobs_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'REJECTED', 'CANCELLED'));

ALTER TABLE ai_auto_comment_jobs
    DROP CHECK ck_ai_auto_comment_jobs_status,
    ADD CONSTRAINT ck_ai_auto_comment_jobs_status
        CHECK (status IN ('PENDING', 'PROCESSING', 'SUCCEEDED', 'FAILED', 'REJECTED', 'CANCELLED'));
