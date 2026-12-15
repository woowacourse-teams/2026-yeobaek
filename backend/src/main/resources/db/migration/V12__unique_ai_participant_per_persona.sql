-- 재초대하면 기존 참여자를 복원하므로 모임·페르소나당 참여자 행은 하나다.
-- 중복 행이 남아 있으면 새 유일 제약 추가가 실패해 기존 제약과 데이터가 그대로 남는다.
ALTER TABLE ai_participants
    ADD CONSTRAINT uk_ai_participants_persona UNIQUE (club_id, persona_id);

ALTER TABLE ai_participants
    DROP INDEX uk_ai_participants_active,
    DROP COLUMN active_guard;
