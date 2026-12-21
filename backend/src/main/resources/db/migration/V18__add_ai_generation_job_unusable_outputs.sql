ALTER TABLE ai_reply_jobs
    ADD COLUMN unusable_outputs VARCHAR(128) NOT NULL DEFAULT '';

ALTER TABLE ai_auto_comment_jobs
    ADD COLUMN unusable_outputs VARCHAR(128) NOT NULL DEFAULT '';
