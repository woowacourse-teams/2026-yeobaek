package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.service.BookCoverUrlResolver;
import yeobaek.backend.support.LogCapture;

class AdminBookServiceTest {

    private static final long DELETED_BOOK_ID = 3L;
    private static final long COVER_BOOK_ID = 5L;

    private final BookManagementRepository books = mock(BookManagementRepository.class);
    private final AdminBookService service = new AdminBookService(
            books, mock(AuthorBookRepository.class), mock(BookCoverUrlResolver.class));

    @Test
    @DisplayName("관리자 도서 삭제 완료 로그는 도서 ID를 포함하고 임의 건수를 제외한다")
    void logBookDeletion() {
        try (var logs = new LogCapture(AdminBookService.class.getName())) {
            service.delete(DELETED_BOOK_ID);

            var event = logs.event("admin.book.delete", "success");
            assertThat(logs.field(event, "bookId")).isEqualTo(DELETED_BOOK_ID);
            assertThat(logs.hasField(event, "resultCount")).isFalse();
        }
    }

    @Test
    @DisplayName("관리자 표지 변경 완료 로그는 도서 ID를 포함하고 임의 건수를 제외한다")
    void logCoverReplacement() {
        given(books.getByIdForUpdate(COVER_BOOK_ID)).willReturn(mock(Book.class));

        try (var logs = new LogCapture(AdminBookService.class.getName())) {
            service.replaceCoverImage(COVER_BOOK_ID, "123e4567-e89b-12d3-a456-426614174000");

            var event = logs.event("admin.book.replaceCoverImage", "success");
            assertThat(logs.field(event, "bookId")).isEqualTo(COVER_BOOK_ID);
            assertThat(logs.hasField(event, "resultCount")).isFalse();
        }
    }
}
