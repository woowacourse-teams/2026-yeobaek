-- 모임 회원의 진도가 갱신됐다는 사실. 회원당 한 행이며, 소비되지 않은 변경은 pending이다.
CREATE TABLE club_progress_changes (
    id BIGINT NOT NULL AUTO_INCREMENT,
    club_member_id BIGINT NOT NULL,
    passage_sequence INT NOT NULL,
    changed_at DATETIME(6) NOT NULL,
    pending BIT(1) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_club_progress_changes_member (club_member_id),
    KEY ix_club_progress_changes_pending (pending, changed_at),
    CONSTRAINT fk_club_progress_changes_member FOREIGN KEY (club_member_id)
        REFERENCES club_members (id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- 초대된 AI가 모임 회원들의 현재 진도를 기준으로 자동 댓글을 계획해야 한다는 요청.
CREATE TABLE ai_auto_comment_plan_requests (
    id BIGINT NOT NULL AUTO_INCREMENT,
    ai_participant_id BIGINT NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_ai_auto_comment_plan_requests_participant (ai_participant_id),
    CONSTRAINT fk_ai_auto_comment_plan_requests_participant FOREIGN KEY (ai_participant_id)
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
