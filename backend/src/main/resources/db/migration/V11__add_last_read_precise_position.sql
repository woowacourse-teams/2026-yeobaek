ALTER TABLE club_member_last_reads
    ADD COLUMN last_read_sentence_id BIGINT NULL,
    ADD COLUMN last_read_character_offset INT NULL,
    ADD KEY fk_club_member_last_reads_sentence (last_read_sentence_id),
    ADD CONSTRAINT fk_club_member_last_reads_sentence
        FOREIGN KEY (last_read_sentence_id) REFERENCES sentences (id);

ALTER TABLE public_room_member_last_reads
    ADD COLUMN last_read_sentence_id BIGINT NULL,
    ADD COLUMN last_read_character_offset INT NULL,
    ADD KEY fk_public_room_member_last_reads_sentence (last_read_sentence_id),
    ADD CONSTRAINT fk_public_room_member_last_reads_sentence
        FOREIGN KEY (last_read_sentence_id) REFERENCES sentences (id);
