package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.admin.dto.AuthorEntryRequest;
import yeobaek.backend.admin.dto.BookUploadRequest;
import yeobaek.backend.admin.dto.BookUploadResponse;
import yeobaek.backend.admin.dto.ChapterUploadRequest;
import yeobaek.backend.admin.dto.PassageUploadRequest;
import yeobaek.backend.admin.dto.SentenceUploadRequest;
import yeobaek.backend.book.domain.Author;
import yeobaek.backend.book.domain.AuthorBook;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.AuthorName;
import yeobaek.backend.book.domain.vo.BookDescription;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.BodyCharacterCount;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ContentSequence;
import yeobaek.backend.book.domain.vo.Isni;
import yeobaek.backend.book.domain.vo.PassageCount;
import yeobaek.backend.book.domain.vo.Publisher;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.AuthorRepository;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.repository.ChapterRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.support.IntegrationTest;

class BookIngestServiceIntegrationTest extends IntegrationTest {

    private static final String COVER_UUID = "123e4567-e89b-12d3-a456-426614174000";
    private static final String COVER_BASE_URL =
            "https://yeobaek-local-book-covers.s3.ap-northeast-2.amazonaws.com/";

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private BookIngestService bookIngestService;
    @Autowired
    private BookManagementRepository bookRepository;
    @Autowired
    private AuthorRepository authorRepository;
    @Autowired
    private AuthorBookRepository authorBookRepository;
    @Autowired
    private ChapterRepository chapterRepository;
    @Autowired
    private PassageRepository passageRepository;
    @Autowired
    private PublicRoomRepository publicRoomRepository;

    @Test
    @DisplayName("업로드 원문과 순번·파생값·메타데이터 및 신규·기존 작가 연결을 함께 저장한다")
    void persistUploadedBookGraph() {
        Author referenced = authorRepository.save(new Author(new AuthorName("참조 작가")));
        Author identified = authorRepository.save(
                new Author(new AuthorName("ISNI 작가"), new Isni("000000012345964X")));
        var description = new BookDescription("일상에서 발견한 작은 변화");
        var tags = List.of("첫사랑", "#반전", "첫사랑");
        var request = new BookUploadRequest(new BookTitle("통합 인제스트"), new Publisher("여백 출판"),
                2026, COVER_UUID, List.of(
                        new AuthorEntryRequest(referenced.getId(), null, null),
                        new AuthorEntryRequest(null, new AuthorName("ISNI 작가"), new Isni("0000-0001-2345-964X")),
                        new AuthorEntryRequest(null, new AuthorName("새 작가"), null)),
                List.of(
                        new ChapterUploadRequest(new ChapterTitle("첫째 장"),
                                List.of(passage("본문", " 내용\n"), passage("\t둘째\n"))),
                        new ChapterUploadRequest(new ChapterTitle("둘째 장"), List.of(passage("다음 문단")))),
                description, List.of("로맨스", "비극"), tags);

        BookUploadResponse response = bookIngestService.upload(request);
        flushAndClear();

        Book stored = bookRepository.getById(response.bookId());
        assertStoredMetadata(stored, request, response);
        assertStoredBody(stored.getId());
        assertThat(authorBookRepository.findAllWithAuthorByBookIdIn(List.of(stored.getId())))
                .extracting(link -> link.getAuthor().getId())
                .contains(referenced.getId(), identified.getId()).hasSize(3);
        assertThat(authorRepository.count()).isEqualTo(3);
        assertThat(publicRoomRepository.findByBookId(stored.getId())).isPresent();
    }

    @Test
    @DisplayName("과거 전체 표지 키는 그대로 저장하고 선택 메타데이터 누락은 빈 값으로 유지한다")
    void persistLegacyUpload() {
        String coverKey = "yeobaek/book-covers/" + COVER_UUID + ".png";
        BookUploadResponse response = bookIngestService.upload(new BookUploadRequest(
                new BookTitle("과거 인제스트"), null, null, coverKey,
                List.of(new AuthorEntryRequest(null, new AuthorName("작자 미상"), null)),
                List.of(new ChapterUploadRequest(new ChapterTitle("첫 장"), List.of(passage("본문")))),
                null, null, null));
        flushAndClear();

        Book stored = bookRepository.getById(response.bookId());
        assertThat(stored.genreValues()).isEmpty();
        assertThat(stored.hashtagValues()).isEmpty();
        assertThat(stored.getDescription()).isNull();
        assertThat(stored.getCoverImageKey()).isEqualTo(coverKey);
        assertThat(response.coverImageUrl()).isEqualTo(COVER_BASE_URL + coverKey);
    }

    @Test
    @DisplayName("삭제된 도서와 같은 서지·작가 구성의 도서는 새 ID로 다시 등록할 수 있다")
    void canRegisterBibliographicTwinOfDeletedBook() {
        Author author = authorRepository.save(new Author(new AuthorName("현진건")));
        Book deleted = bookRepository.save(new Book(new BookTitle("운수 좋은 날"), new Publisher("자체 제작"),
                1924, 1, null, null, null, null, null));
        authorBookRepository.save(new AuthorBook(author, deleted));
        bookRepository.delete(deleted.getId());
        var request = new BookUploadRequest(new BookTitle("운수 좋은 날"), new Publisher("자체 제작"), 1924, null,
                List.of(new AuthorEntryRequest(author.getId(), null, null)),
                List.of(new ChapterUploadRequest(new ChapterTitle("첫 장"), List.of(passage("본문")))),
                null, null, null);

        BookUploadResponse response = bookIngestService.upload(request);
        flushAndClear();

        assertThat(response.bookId()).isNotEqualTo(deleted.getId());
        assertThat(bookRepository.findAll()).hasSize(2);
    }

    private void assertStoredMetadata(Book stored, BookUploadRequest request, BookUploadResponse response) {
        assertThat(stored)
                .extracting(Book::getTitle, Book::getPublisher, Book::getPublishedYear, Book::getDescription,
                        Book::getBodyCharacterCount, Book::getPassageCount, Book::getCoverImageKey)
                .containsExactly(request.title(), request.publisher(), 2026, request.description(),
                        new BodyCharacterCount(12), new PassageCount(3), COVER_UUID);
        assertThat(stored.genreValues()).containsExactlyInAnyOrder("로맨스", "비극");
        assertThat(stored.hashtagValues()).containsExactlyInAnyOrderElementsOf(request.hashtags());
        assertThat(response).extracting(BookUploadResponse::coverImageUrl, BookUploadResponse::passageCount)
                .containsExactly(COVER_BASE_URL + "yeobaek/book-covers/" + COVER_UUID, 3);
    }

    private void assertStoredBody(Long bookId) {
        assertThat(chapterRepository.findAllByBookIdOrderBySequenceAsc(bookId))
                .extracting(Chapter::getTitle, Chapter::getSequence)
                .containsExactly(
                        tuple("첫째 장", new ContentSequence(1)),
                        tuple("둘째 장", new ContentSequence(2)));
        List<Passage> passages = passageRepository.findRangeByBookId(bookId, 1, 3);
        assertThat(passages).extracting(Passage::getSequence)
                .containsExactly(new ContentSequence(1), new ContentSequence(2), new ContentSequence(3));
        assertThat(passages.getFirst().getSentences()).extracting("sequence", "content")
                .containsExactly(tuple(new ContentSequence(1), "본문"), tuple(new ContentSequence(2), " 내용\n"));
        assertThat(passages.get(1).getSentences()).extracting("content").containsExactly("\t둘째\n");
        assertThat(passages.get(2).getSentences()).extracting("content").containsExactly("다음 문단");
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private PassageUploadRequest passage(String... contents) {
        return new PassageUploadRequest(java.util.Arrays.stream(contents)
                .map(SentenceContent::new)
                .map(SentenceUploadRequest::new)
                .toList());
    }
}
