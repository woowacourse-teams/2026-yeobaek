package yeobaek.backend.book.domain.vo;

import jakarta.persistence.Embeddable;
import jakarta.persistence.Embedded;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;

@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReadingPosition {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "passage_id")
    private Passage passage;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sentence_id")
    private Sentence sentence;

    @Embedded
    private CharacterOffset characterOffset;

    private ReadingPosition(Passage passage, Sentence sentence, CharacterOffset characterOffset) {
        this.passage = passage;
        this.sentence = sentence;
        this.characterOffset = characterOffset;
    }

    public static ReadingPosition of(Passage passage, Sentence sentence, int characterOffset) {
        validateSentenceBelongsToPassage(passage, sentence);
        CharacterOffset offset = sentence.createCharacterOffset(characterOffset);
        return new ReadingPosition(passage, sentence, offset);
    }

    public ContentSequence passageSequence() {
        return passage.getSequence();
    }

    private static void validateSentenceBelongsToPassage(Passage passage, Sentence sentence) {
        if (!sentence.belongsToPassage(passage.getId())) {
            throw new IllegalArgumentException("문장이 요청한 문단에 속하지 않습니다.");
        }
    }
}
