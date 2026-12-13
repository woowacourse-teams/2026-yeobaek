package yeobaek.backend.book.domain.vo;

import java.util.List;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;

public final class ReadingPositionFixture {

    private ReadingPositionFixture() {
    }

    public static ReadingPosition at(int passageSequence, int sentenceSequence, int characterOffset) {
        Book book = new Book(new BookTitle("책"), null, null, 2, null, null, null, List.of(), List.of());
        Chapter chapter = new Chapter(book, new ChapterTitle("1장"), 1);
        Passage firstPassage = passage(chapter, 1, 1043L, 5014L, 5013L);
        Passage secondPassage = passage(chapter, 2, 1042L, 5012L, 5011L);
        Passage passage = List.of(firstPassage, secondPassage).get(passageSequence - 1);
        Sentence sentence = passage.getSentences().get(sentenceSequence - 1);
        return ReadingPosition.of(passage, sentence, characterOffset);
    }

    private static Passage passage(Chapter chapter, int sequence, long passageId,
                                   long firstSentenceId, long secondSentenceId) {
        Passage passage = new Passage(chapter, sequence,
                List.of(new SentenceContent("첫 번째 문장의 본문"), new SentenceContent("두 번째 문장의 본문")));
        ReflectionTestUtils.setField(passage, "id", passageId);
        ReflectionTestUtils.setField(passage.getSentences().getFirst(), "id", firstSentenceId);
        ReflectionTestUtils.setField(passage.getSentences().get(1), "id", secondSentenceId);
        return passage;
    }

}
