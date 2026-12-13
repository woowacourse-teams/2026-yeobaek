-- AI 자동 댓글 구간 계산에 쓰는 문단 글자 수. CHAR_LENGTH는 Java의 코드 포인트 수와 같다.
ALTER TABLE passages
    ADD COLUMN character_count INT NULL;

UPDATE passages p
    LEFT JOIN (SELECT passage_id, SUM(CHAR_LENGTH(content)) AS character_count
               FROM sentences
               GROUP BY passage_id) s ON s.passage_id = p.id
SET p.character_count = COALESCE(s.character_count, 0);

ALTER TABLE passages
    MODIFY character_count INT NOT NULL;
