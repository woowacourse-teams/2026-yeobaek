package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 작업 스레드가 준비 데이터를 읽고 별도 트랜잭션을 커밋하므로 테스트 트랜잭션으로 격리하지 않는다.
class AdminBookServiceConcurrencyTest extends DatabaseCleaningIntegrationTest {

    @Autowired
    private AdminBookService adminBookService;

    @Autowired
    private BookManagementRepository bookRepository;

    @Test
    @DisplayName("동시에 같은 도서를 삭제하면 한 요청만 성공한다")
    void allowOnlyOneConcurrentDeletion() throws Exception {
        // 동시 삭제 중 한 요청만 성공해야 한다. 근거: docs/ADR/기술_도서_소프트_삭제와_활성_보관_조회_경계_분리.md
        Book book = bookRepository.save(new Book(new BookTitle("동시 삭제"), null, null, 1, null, null, null, null, null));
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<String> deletion = () -> {
            start.await();
            try {
                adminBookService.delete(book.getId());
                return "SUCCESS";
            } catch (BadRequestException exception) {
                return exception.getCode().name();
            }
        };

        try (ExecutorService executor = Executors.newFixedThreadPool(2)) {
            Future<String> first = executor.submit(deletion);
            Future<String> second = executor.submit(deletion);

            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("SUCCESS", "BOOK_NOT_AVAILABLE");
        }
    }
}
