ALTER TABLE ai_reply_jobs
    ADD COLUMN unusable_output_failures INT NOT NULL DEFAULT 0;

ALTER TABLE ai_auto_comment_jobs
    ADD COLUMN unusable_output_failures INT NOT NULL DEFAULT 0;
