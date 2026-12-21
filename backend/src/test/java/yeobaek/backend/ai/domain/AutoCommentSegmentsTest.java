package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ContentSequence;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.domain.vo.SentenceContent;

class AutoCommentSegmentsTest {

    private static final Passage NOT_READ = null;

    @Test
    @DisplayName("누적 글자 수가 1500자에 이른 문단에서 구간을 끊는다")
    void splitsAtPassageReachingTargetLength() {
        AutoCommentSegments segments = new AutoCommentSegments(List.of(600, 900, 700, 800, 500));

        assertThat(segments.upcomingAfter(NOT_READ))
                .containsExactly(new PassageRange(1, 2), new PassageRange(3, 4));
    }

    @Test
    @DisplayName("1500자를 넘는 문단은 혼자 한 구간이 되고, 마지막 짧은 문단들도 한 구간이 된다")
    void keepsLongPassageAndShortTailAsSegments() {
        AutoCommentSegments segments = new AutoCommentSegments(List.of(2000, 200, 100));

        assertThat(segments.upcomingAfter(NOT_READ))
                .containsExactly(new PassageRange(1, 1), new PassageRange(2, 3));
    }

    @Test
    @DisplayName("읽은 문단이 속한 구간 다음의 두 구간을 고른다")
    void selectsTwoSegmentsAfterReadPassage() {
        AutoCommentSegments segments = new AutoCommentSegments(List.of(1500, 750, 750, 1500, 1500, 1500));

        assertThat(segments.upcomingAfter(new ContentSequence(2)))
                .containsExactly(new PassageRange(4, 4), new PassageRange(5, 5));
    }

    @Test
    @DisplayName("아직 읽은 문단이 없는 독자는 책 처음 두 구간을, 읽은 독자는 읽은 문단 다음 두 구간을 고른다")
    void selectsUpcomingSegmentsForReader() {
        AutoCommentSegments segments = new AutoCommentSegments(List.of(1500, 1500, 1500, 1500));
        Chapter chapter = new Chapter(new Book(new BookTitle("책"), null, null, 4, null, null, null, null, null),
                new ChapterTitle("1장"), 1);
        Passage secondPassage = new Passage(chapter, 2, List.of(new SentenceContent("본문")));

        assertThat(segments.upcomingAfter(NOT_READ)).containsExactly(new PassageRange(1, 1), new PassageRange(2, 2));
        assertThat(segments.upcomingAfter(secondPassage))
                .containsExactly(new PassageRange(3, 3), new PassageRange(4, 4));
    }

    @Test
    @DisplayName("책의 끝에 가까우면 남은 구간만 고른다")
    void selectsOnlyRemainingSegmentsNearEnd() {
        AutoCommentSegments segments = new AutoCommentSegments(List.of(1500, 1500, 1500));

        assertThat(segments.upcomingAfter(new ContentSequence(2))).containsExactly(new PassageRange(3, 3));
        assertThat(segments.upcomingAfter(new ContentSequence(3))).isEmpty();
    }

    @Test
    @DisplayName("도서에 없는 문단을 기준으로 구간을 고를 수 없다")
    void rejectsPassageOutsideBook() {
        AutoCommentSegments segments = new AutoCommentSegments(List.of(1500, 1500));

        assertThatThrownBy(() -> segments.upcomingAfter(new ContentSequence(3)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("문단이 없거나 글자 수가 올바르지 않으면 구간을 나눌 수 없다")
    void rejectsInvalidCharacterCounts() {
        assertThatThrownBy(() -> new AutoCommentSegments(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AutoCommentSegments(List.of(100, -1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AutoCommentSegments(Arrays.asList(100, null)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
