ALTER TABLE ai_reply_jobs
    ADD COLUMN lease_until DATETIME(6) NULL,
    ADD COLUMN claim_count INT NOT NULL DEFAULT 0,
    ADD COLUMN recoveries INT NOT NULL DEFAULT 0,
    ADD KEY ix_ai_reply_jobs_lease (status, lease_until, id);

ALTER TABLE ai_auto_comment_jobs
    ADD COLUMN lease_until DATETIME(6) NULL,
    ADD COLUMN claim_count INT NOT NULL DEFAULT 0,
    ADD COLUMN recoveries INT NOT NULL DEFAULT 0,
    ADD KEY ix_ai_auto_comment_jobs_lease (status, lease_until, id);

-- 재시도 기록이 생기기 전부터 멈춘 작업은 첫 시도 후 4시간이 지났는지 알 수 없으므로 실패로 끝낸다.
UPDATE ai_reply_jobs
SET status = 'FAILED'
WHERE status = 'PROCESSING' AND first_attempted_at IS NULL;

UPDATE ai_auto_comment_jobs
SET status = 'FAILED'
WHERE status = 'PROCESSING' AND first_attempted_at IS NULL;

-- 처리 기한이 생기기 전에 멈춘 작업도 복구되도록 기한을 준다.
-- 배포 중 이전 서버가 처리하고 있는 작업은 기한 안에 끝나므로 다시 가져가지 않는다.
UPDATE ai_reply_jobs
SET lease_until = CURRENT_TIMESTAMP(6) + INTERVAL 60 SECOND
WHERE status = 'PROCESSING';

UPDATE ai_auto_comment_jobs
SET lease_until = CURRENT_TIMESTAMP(6) + INTERVAL 60 SECOND
WHERE status = 'PROCESSING';
