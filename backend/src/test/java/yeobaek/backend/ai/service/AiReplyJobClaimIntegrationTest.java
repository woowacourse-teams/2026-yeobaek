package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 서로 다른 워커의 실제 트랜잭션과 잠금을 검증하므로 테스트 트랜잭션을 사용하지 않는다.
class AiReplyJobClaimIntegrationTest extends DatabaseCleaningIntegrationTest {

    private static final long QUESTION_COMMENT_ID = 101L;
    private static final long QUESTION_WRITER_ID = 201L;

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiReplyJobs jobs;
    @Autowired
    private PlatformTransactionManager transactionManager;

    /**
     * 목적: 여러 워커가 같은 답변 작업을 동시에 실행하는 것을 방지한다.
     * 방법: 첫 워커의 선점 트랜잭션을 유지한 동안 두 번째 워커가 같은 작업을 가져가지 않는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 답변 신뢰성 요구사항.
     */
    @Test
    @DisplayName("다른 워커가 선점 중인 작업은 가져가지 않는다")
    void skipsJobLockedByAnotherWorker() throws Exception {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> enqueueJob());

        var firstWorkerClaimed = new CountDownLatch(1);
        var releaseFirstWorker = new CountDownLatch(1);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var firstClaim = executor.submit(() -> transaction.execute(status -> {
                AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
                firstWorkerClaimed.countDown();
                awaitRelease(releaseFirstWorker);
                return work;
            }));

            try {
                assertThat(firstWorkerClaimed.await(5, TimeUnit.SECONDS)).isTrue();
                assertThat(jobs.claimPendingJob()).isEmpty();
            } finally {
                releaseFirstWorker.countDown();
            }

            assertThat(firstClaim.get(5, TimeUnit.SECONDS))
                    .extracting(AiReplyJobs.Work::questionCommentId)
                    .isEqualTo(QUESTION_COMMENT_ID);
        }
    }

    private void enqueueJob() {
        var book = new Book(new BookTitle("AI 동시 선점 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var club = new Club(new ClubName("동시 선점 모임"), book, new JoinCode("AICLA1"));
        entityManager.persist(club);
        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다");
        entityManager.persist(persona);
        var participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        jobs.enqueue(club.getId(), QUESTION_COMMENT_ID, QUESTION_WRITER_ID, participant.getId());
    }

    private void awaitRelease(CountDownLatch releaseFirstWorker) {
        try {
            if (!releaseFirstWorker.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("첫 워커의 선점 트랜잭션을 해제하지 못했습니다.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("선점 테스트 대기가 중단되었습니다.", exception);
        }
    }
}
