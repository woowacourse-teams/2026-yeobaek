package yeobaek.backend.book.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.support.IntegrationTest;

// 목차 범위·문단 글자 수 집계와 본문 범위의 도서 격리·정렬은 저장소의 사용자 정의 쿼리를 검증한다.
class PassageRepositoryTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private BookManagementRepository bookRepository;

    @Autowired
    private ChapterRepository chapterRepository;

    @Autowired
    private PassageRepository passageRepository;

    @Test
    @DisplayName("목차별 본문 범위는 같은 책의 문단만 집계한다")
    void chapterRanges() {
        Book book = book("대상 책");
        Chapter first = chapterRepository.save(new Chapter(book, new ChapterTitle("첫 장"), 1));
        Chapter second = chapterRepository.save(new Chapter(book, new ChapterTitle("둘째 장"), 2));
        passage(first, 3);
        passage(second, 4);
        passage(first, 1);
        Chapter unrelated = chapterRepository.save(new Chapter(book("다른 책"), new ChapterTitle("첫 장"), 1));
        passage(unrelated, 99);

        assertThat(passageRepository.findChapterRangesByBookId(book.getId()))
                .extracting(range -> tuple(range.getChapterId(), range.getStartSequence(), range.getEndSequence()))
                .containsExactlyInAnyOrder(tuple(first.getId(), 1, 3), tuple(second.getId(), 4, 4));
    }

    @Test
    @DisplayName("본문 범위는 양끝을 포함하고 도서별 전체 순서대로 반환한다")
    void inclusiveRangeInBookOrder() {
        Book book = book("대상 책");
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("첫 장"), 1));
        passage(chapter, 3);
        passage(chapter, 1);
        passageRepository.save(new Passage(chapter, 2,
                List.of(new SentenceContent("첫 문장. "), new SentenceContent("\n둘째 문장."))));
        Chapter unrelated = chapterRepository.save(new Chapter(book("다른 책"), new ChapterTitle("첫 장"), 1));
        passage(unrelated, 2);

        entityManager.flush();
        entityManager.clear();

        List<Passage> passages = passageRepository.findRangeByBookId(book.getId(), 2, 3);

        assertThat(passages).extracting(passage -> passage.getSequence().value()).containsExactly(2, 3);
        assertThat(passages.getFirst().getSentences())
                .extracting(sentence -> tuple(sentence.getSequence().value(), sentence.getContent()))
                .containsExactly(tuple(1, "첫 문장. "), tuple(2, "\n둘째 문장."));
    }

    @Test
    @DisplayName("문단 글자 수는 같은 책의 문단 순서대로 문장 글자를 공백과 개행까지 세고, 이모지는 한 글자로 센다")
    void characterCountsInBookOrder() {
        Book book = book("대상 책");
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("첫 장"), 1));
        passage(chapter, 2);
        passageRepository.save(new Passage(chapter, 1,
                List.of(new SentenceContent("첫 문장. "), new SentenceContent("😀\n"))));
        passage(chapterRepository.save(new Chapter(book("다른 책"), new ChapterTitle("첫 장"), 1)), 1);

        entityManager.flush();

        assertThat(passageRepository.findCharacterCountsByBookId(book.getId())).containsExactly(8L, 2L);
    }

    private Book book(String title) {
        return bookRepository.save(new Book(new BookTitle(title), null, null, 100, null, null, null, null, null));
    }

    private void passage(Chapter chapter, int sequence) {
        passageRepository.save(new Passage(chapter, sequence, List.of(new SentenceContent("본문"))));
    }
}
