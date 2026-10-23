package yeobaek.backend.book.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class CharacterOffsetTest {

    @Test
    @DisplayName("글자 위치는 0 이상이어야 한다")
    void requiresNonNegativeOffset() {
        SentenceContent content = new SentenceContent("가나다라마바사아");

        assertThat(CharacterOffset.of(0, content).value()).isZero();
        assertThat(CharacterOffset.of(7, content).value()).isEqualTo(7);
        assertThatThrownBy(() -> CharacterOffset.of(-1, content))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> CharacterOffset.of(Integer.MIN_VALUE, content))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @MethodSource("validSentenceOffsets")
    @DisplayName("문장 안의 글자 시작 위치는 허용하며 공백과 개행도 위치에 포함한다")
    void allowsCharacterStartWithinSentence(String text, int value) {
        SentenceContent content = new SentenceContent(text);

        CharacterOffset offset = CharacterOffset.of(value, content);

        assertThat(offset.value()).isEqualTo(value);
    }

    private static Stream<Arguments> validSentenceOffsets() {
        return Stream.of(
                Arguments.of("가나다", 0),
                Arguments.of("가나다", 2),
                Arguments.of(" 가\n나 ", 0),
                Arguments.of(" 가\n나 ", 2), // 개행도 위치 하나를 차지한다.
                Arguments.of(" 가\n나 ", 3),
                Arguments.of(" 가\n나 ", 4),
                Arguments.of("😀나", 0),
                Arguments.of("😀나", 2), // 😀는 UTF-16 두 칸이므로 '나'는 위치 2에서 시작한다.
                Arguments.of("e\u0301나", 2),
                Arguments.of("👩\u200D💻나", 5));
    }

    @ParameterizedTest
    @MethodSource("outOfRangeSentenceOffsets")
    @DisplayName("문장 길이와 같거나 그보다 큰 글자 위치는 거절한다")
    void rejectsOffsetAtOrBeyondSentenceEnd(String text, int value) {
        SentenceContent content = new SentenceContent(text);

        assertThatThrownBy(() -> CharacterOffset.of(value, content))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Stream<Arguments> outOfRangeSentenceOffsets() {
        return Stream.of(
                Arguments.of("가나다", 3),
                Arguments.of("가나다", 4),
                Arguments.of("😀", 2));
    }

    @ParameterizedTest
    @MethodSource("offsetsInsideDisplayedCharacter")
    @DisplayName("한 글자로 보이는 문자나 이모지를 중간에서 나누는 위치는 거절한다")
    void rejectsOffsetInsideDisplayedCharacter(String text, int value) {
        SentenceContent content = new SentenceContent(text);

        assertThatThrownBy(() -> CharacterOffset.of(value, content))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static Stream<Arguments> offsetsInsideDisplayedCharacter() {
        return Stream.of(
                Arguments.of("😀나", 1), // 😀를 이루는 UTF-16 두 칸 사이
                Arguments.of("e\u0301나", 1), // e와 악센트가 합쳐진 é의 중간
                Arguments.of("👩\u200D💻나", 2), // 👩‍💻를 이루는 사람과 연결 문자 사이
                Arguments.of("👩\u200D💻나", 3), // 👩‍💻를 이루는 연결 문자와 컴퓨터 사이
                Arguments.of("👍🏽나", 2), // 👍🏽를 이루는 손과 피부색 사이
                Arguments.of("🇰🇷나", 2)); // 국기 하나를 이루는 두 문자 사이
    }
}
