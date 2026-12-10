package yeobaek.backend.club.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.PassageCount;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

class ClubTest {

    @Test
    @DisplayName("1~20자 이름으로 모임을 생성할 수 있다")
    void createWithValidName() {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);

        assertThatCode(() -> new Club(new ClubName("모"), book, new JoinCode("CODE01")))
                .doesNotThrowAnyException();
        assertThat(new Club(new ClubName("가".repeat(20)), book, new JoinCode("CODE01")).getName()).hasSize(20);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("이름이 없거나 공백뿐이면 모임 생성에 실패한다")
    void rejectBlankName(String name) {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);

        assertThatThrownBy(() -> new Club(new ClubName(name), book, new JoinCode("CODE01")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("이름이 20자를 넘으면 모임 생성에 실패한다")
    void rejectTooLongName() {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);

        assertThatThrownBy(() -> new Club(new ClubName("가".repeat(21)), book, new JoinCode("CODE01")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("모임의 도서에 속한 본문이면 읽는 중이라고 판단한다")
    void isReadingOwnBookPassage() {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", 1L);
        Chapter chapter = new Chapter(book, new ChapterTitle("1장"), 1);
        Passage passage = new Passage(chapter, 1, Collections.singletonList(new SentenceContent("본문")));
        Club club = new Club(new ClubName("1기"), book, new JoinCode("CODE01"));

        assertThat(club.isReading(passage)).isTrue();
    }

    @Test
    @DisplayName("모임의 도서에 속하지 않은 본문이면 읽는 중이 아니라고 판단한다")
    void isNotReadingOtherBookPassage() {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", 1L);
        Book otherBook = new Book(new BookTitle("다른 제목"), null, null, 1, null, null, null, null, null);
        ReflectionTestUtils.setField(otherBook, "id", 2L);
        Chapter otherChapter = new Chapter(otherBook, new ChapterTitle("1장"), 1);
        Passage otherPassage = new Passage(otherChapter, 1, Collections.singletonList(new SentenceContent("다른 본문")));
        Club club = new Club(new ClubName("1기"), book, new JoinCode("CODE01"));

        assertThat(club.isReading(otherPassage)).isFalse();
    }

    @Test
    @DisplayName("모임의 총 본문 개수는 도서의 본문 개수와 같다")
    void totalPassageCountDelegatesToBook() {
        Book book = new Book(new BookTitle("제목"), null, null, 7, null, null, null, null, null);
        Club club = new Club(new ClubName("1기"), book, new JoinCode("CODE01"));

        assertThat(club.totalPassageCount()).isEqualTo(new PassageCount(7));
    }

    @Test
    @DisplayName("모임의 이용 가능한 도서에 속한 문단은 읽을 수 있다")
    void allowsReadablePassage() {
        Book book = book(1L);
        Club club = new Club(new ClubName("1기"), book, new JoinCode("CODE01"));
        Passage passage = passage(book);

        assertThatCode(() -> club.ensureReadablePassage(passage)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("다른 도서에 속한 문단은 읽을 수 없다")
    void rejectsOtherBookPassage() {
        Club club = new Club(new ClubName("1기"), book(1L), new JoinCode("CODE01"));
        Passage passage = passage(book(2L));

        assertThatThrownBy(() -> club.ensureReadablePassage(passage))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
    }

    @Test
    @DisplayName("삭제된 모임 도서의 문단은 읽을 수 없다")
    void rejectsDeletedBookPassage() {
        Book book = book(1L);
        Club club = new Club(new ClubName("1기"), book, new JoinCode("CODE01"));
        Passage passage = passage(book);
        book.delete();

        assertThatThrownBy(() -> club.ensureReadablePassage(passage))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE));
    }

    private Book book(Long id) {
        Book book = new Book(new BookTitle("제목"), null, null, 1, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", id);
        return book;
    }

    private Passage passage(Book book) {
        Chapter chapter = new Chapter(book, new ChapterTitle("1장"), 1);
        return new Passage(chapter, 1, Collections.singletonList(new SentenceContent("본문")));
    }
}
