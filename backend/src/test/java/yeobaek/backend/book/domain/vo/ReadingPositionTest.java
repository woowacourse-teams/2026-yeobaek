package yeobaek.backend.book.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;

class ReadingPositionTest {

    private final Book book = new Book(new BookTitle("제목"), null, null, 4, null, null, null, List.of(), List.of());
    private final Chapter chapter = new Chapter(book, new ChapterTitle("1장"), 1);

    @Test
    @DisplayName("읽기 위치에서 문단·문장·글자 위치와 문단 순서를 조회할 수 있다")
    void exposesReadingPositionAndPassageSequence() {
        SentenceContent firstContent = new SentenceContent("첫 번째 문장");
        SentenceContent secondContent = new SentenceContent("두 번째 문장");
        Passage passage = new Passage(chapter, 3, List.of(firstContent, secondContent));
        Sentence sentence = passage.getSentences().get(1);
        CharacterOffset expectedOffset = CharacterOffset.of(3, secondContent);
        ReflectionTestUtils.setField(passage, "id", 1042L);
        ReflectionTestUtils.setField(sentence, "id", 5012L);

        ReadingPosition position = ReadingPosition.of(passage, sentence, 3);

        assertThat(position.getPassage()).isSameAs(passage);
        assertThat(position.getSentence()).isSameAs(sentence);
        assertThat(position.getCharacterOffset()).isEqualTo(expectedOffset);
        assertThat(position.passageSequence()).isEqualTo(new ContentSequence(3));
    }

    @Test
    @DisplayName("조회한 문장이 요청한 문단에 속하지 않으면 읽기 위치를 생성할 수 없다")
    void rejectsSentenceFromAnotherPassage() {
        Passage passage = new Passage(chapter, 1, List.of(new SentenceContent("요청 문단의 문장")));
        Passage anotherPassage = new Passage(chapter, 2, List.of(new SentenceContent("다른 문단의 문장")));
        Sentence anotherSentence = anotherPassage.getSentences().getFirst();
        ReflectionTestUtils.setField(passage, "id", 1042L);
        ReflectionTestUtils.setField(anotherPassage, "id", 1043L);
        ReflectionTestUtils.setField(anotherSentence, "id", 5013L);

        assertThatThrownBy(() -> ReadingPosition.of(passage, anotherSentence, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("조회한 문장의 길이를 벗어나면 읽기 위치를 생성할 수 없다")
    void validatesOffsetAgainstSelectedSentence() {
        Passage passage = new Passage(chapter, 1, List.of(new SentenceContent("짧다")));
        Sentence sentence = passage.getSentences().getFirst();
        ReflectionTestUtils.setField(passage, "id", 1042L);
        ReflectionTestUtils.setField(sentence, "id", 5012L);

        assertThatThrownBy(() -> ReadingPosition.of(passage, sentence, 3))
                .isInstanceOf(IllegalArgumentException.class);
    }

}
