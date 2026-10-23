package yeobaek.backend.book.domain.vo;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.text.BreakIterator;
import java.util.Locale;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;

@Embeddable
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CharacterOffset {

    @Column(name = "value", nullable = false)
    private int offset;

    private CharacterOffset(int value) {
        this.offset = value;
    }

    private static void validateNonNegative(int value) {
        if (value < 0) {
            throw new IllegalArgumentException("글자 위치는 0 이상이어야 합니다.");
        }
    }

    private static void validateOffsetBeforeSentenceEnd(int value, String text) {
        if (value >= text.length()) {
            throw new IllegalArgumentException("글자 위치는 문장 길이보다 작아야 합니다.");
        }
    }

    private static void validateCharacterBoundary(int value, String text) {
        BreakIterator characters = BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        if (!characters.isBoundary(value)) {
            throw new IllegalArgumentException("글자 위치는 한 글자의 중간을 가리킬 수 없습니다.");
        }
    }

    public static CharacterOffset of(int value, SentenceContent content) {
        validateNonNegative(value);
        String text = content.value();
        validateOffsetBeforeSentenceEnd(value, text);
        validateCharacterBoundary(value, text);
        return new CharacterOffset(value);
    }

    public int value() {
        return offset;
    }
}
