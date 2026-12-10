package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import yeobaek.backend.admin.dto.AuthorEntryRequest;
import yeobaek.backend.admin.dto.BookUploadRequest;
import yeobaek.backend.admin.dto.ChapterUploadRequest;
import yeobaek.backend.admin.dto.PassageUploadRequest;
import yeobaek.backend.admin.dto.SentenceUploadRequest;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.AuthorName;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.AuthorRepository;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.repository.ChapterRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 서비스 프록시가 트랜잭션을 끝낸 뒤 저장 결과를 확인해야 실제 롤백 실패를 잡을 수 있다.
class BookIngestServiceTransactionTest extends DatabaseCleaningIntegrationTest {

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

    @MockitoSpyBean
    private PassageRepository passageRepository;

    @Autowired
    private PublicRoomRepository publicRoomRepository;

    @Test
    @DisplayName("본문 저장 중 실패하면 도서와 공개방 및 작가·목차를 함께 롤백한다")
    void rollsBackPartialUpload() {
        // 업로드 실패 시 아무것도 저장되지 않아야 한다. 근거: docs/API.md의 도서 업로드 계약.
        var failure = new IllegalStateException("passage persistence failed");
        doThrow(failure).when(passageRepository).save(any(Passage.class));
        var request = new BookUploadRequest(new BookTitle("롤백 대상"), null, null, null,
                List.of(new AuthorEntryRequest(null, new AuthorName("작자 미상"), null)),
                List.of(new ChapterUploadRequest(new ChapterTitle("1장"),
                        List.of(new PassageUploadRequest(
                                List.of(new SentenceUploadRequest(new SentenceContent("본문"))))))), null, null, null);

        assertThatThrownBy(() -> bookIngestService.upload(request)).isSameAs(failure);

        var remainingRows = Map.of(
                "도서", bookRepository.count(),
                "공개방", publicRoomRepository.count(),
                "작가", authorRepository.count(),
                "도서·작가 연결", authorBookRepository.count(),
                "목차", chapterRepository.count(),
                "본문", passageRepository.count());
        assertThat(remainingRows).allSatisfy((table, count) -> assertThat(count).as(table).isZero());
    }
}
