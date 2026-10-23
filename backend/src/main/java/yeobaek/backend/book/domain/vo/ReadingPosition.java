package yeobaek.backend.book.domain.vo;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import yeobaek.backend.book.domain.Sentence;

@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReadingPosition {

    @Column(name = "passage_id", nullable = false)
    private Long passageId;

    @Column(name = "sentence_id", nullable = false)
    private Long sentenceId;

    @Embedded
    @AttributeOverride(name = "offset", column = @Column(name = "character_offset", nullable = false))
    private CharacterOffset characterOffset;

    private ReadingPosition(Long passageId, Long sentenceId, CharacterOffset characterOffset) {
        this.passageId = passageId;
        this.sentenceId = sentenceId;
        this.characterOffset = characterOffset;
    }

    public static ReadingPosition of(Long passageId, Sentence sentence, int characterOffset) {
        validateSentenceBelongsToPassage(passageId, sentence);
        CharacterOffset offset = sentence.createCharacterOffset(characterOffset);
        return new ReadingPosition(passageId, sentence.getId(), offset);
    }

    private static void validateSentenceBelongsToPassage(Long passageId, Sentence sentence) {
        if (!sentence.belongsToPassage(passageId)) {
            throw new IllegalArgumentException("문장이 요청한 문단에 속하지 않습니다.");
        }
    }
}
