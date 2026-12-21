package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static yeobaek.backend.ai.domain.AiAutoCommentJob.Status.CANCELLED;
import static yeobaek.backend.ai.domain.AiAutoCommentJob.Status.PENDING;
import static yeobaek.backend.ai.domain.AiAutoCommentJob.Status.REJECTED;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiUnusableOutputs;
import yeobaek.backend.ai.repository.AiAutoCommentJobRepository;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.IntegrationTest;

class AiAutoCommentJobsTest extends IntegrationTest {

    private static final AiGenerationException PROVIDER_FAILURE =
            new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류");

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiAutoCommentJobs jobs;
    @Autowired
    private AiAutoCommentJobRepository repository;

    private Long jobId;

    @BeforeEach
    void setUp() {
        var book = new Book(new BookTitle("자동 댓글 재시도 도서"), null, null, 2, null, null, null, null, null);
        entityManager.persist(book);
        var club = new Club(new ClubName("재시도 모임"), book, new JoinCode("RETRY1"));
        entityManager.persist(club);
        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다");
        entityManager.persist(persona);
        var participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        var job = new AiAutoCommentJob(participant.getId(), new PassageRange(1, 2), LocalDateTime.now());
        entityManager.persist(job);
        entityManager.flush();
        jobId = job.getId();
    }

    @Test
    @DisplayName("선점한 작업의 시도 이력을 반환한다")
    void claimsWorkWithAttempts() {
        AiAutoCommentJobs.Work work = jobs.claimPendingJob().orElseThrow();

        assertThat(work.attempts().consecutiveFailures()).isZero();
    }

    @Test
    @DisplayName("재시도를 예약하면 대기로 되돌리고 연속 실패 수를 늘린다")
    void returnsWorkToPending() {
        AiAutoCommentJobs.Work work = jobs.claimPendingJob().orElseThrow();

        assertThat(jobs.scheduleRetry(work, LocalDateTime.now().plusMinutes(1), PROVIDER_FAILURE))
                .isTrue();

        assertThat(storedJob())
                .extracting(AiAutoCommentJob::getStatus, AiAutoCommentJob::getConsecutiveFailures)
                .containsExactly(PENDING, 1);
    }

    @Test
    @DisplayName("모델 출력 실패로 예약한 재시도만 그 출력을 낸 제공자의 실패 수를 늘리고, 재처리하면 처음부터 다시 센다")
    void countsUnusableOutputPerProvider() {
        jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                unusableOutputFrom(AiProvider.OPENAI));
        entityManager.clear();
        jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                PROVIDER_FAILURE);
        entityManager.clear();
        jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                unusableOutputFrom(AiProvider.ANTHROPIC));
        entityManager.clear();

        AiAutoCommentJobs.Work retried = jobs.claimPendingJob().orElseThrow();
        assertThat(retried.attempts().consecutiveFailures()).isEqualTo(3);
        assertThat(retried.attempts().unusableOutputs()).isEqualTo(new AiUnusableOutputs(
                Map.of(AiProvider.OPENAI, 1, AiProvider.ANTHROPIC, 1)));

        jobs.fail(retried);
        entityManager.clear();
        jobs.reopen(jobId);
        assertThat(jobs.claimPendingJob().orElseThrow().attempts().unusableOutputs()).isEqualTo(AiUnusableOutputs.NONE);
    }

    /**
     * 목적: 재시도를 기다리는 동안 생성 스레드를 붙잡지 않고 다른 자동 댓글을 먼저 처리한다.
     * 방법: 다음 시도 시각이 오지 않은 작업은 선점하지 않는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 생성 재시도.
     */
    @Test
    @DisplayName("다음 시도 시각이 오지 않은 작업은 선점하지 않는다")
    void skipsWorkBeforeNextAttemptTime() {
        AiAutoCommentJobs.Work work = jobs.claimPendingJob().orElseThrow();
        jobs.scheduleRetry(work, LocalDateTime.now().plusMinutes(1), PROVIDER_FAILURE);
        entityManager.clear();

        assertThat(jobs.claimPendingJob()).isEmpty();
    }

    @Test
    @DisplayName("다음 시도 시각이 지난 작업은 첫 시도 시각을 유지하고 연속 실패 수를 이어 받아 다시 선점한다")
    void keepsAttemptHistory() {
        AiAutoCommentJobs.Work first = jobs.claimPendingJob().orElseThrow();
        jobs.scheduleRetry(first, LocalDateTime.now().minusSeconds(1), PROVIDER_FAILURE);
        entityManager.clear();

        AiAutoCommentJobs.Work retried = jobs.claimPendingJob().orElseThrow();

        assertThat(retried.attempts().consecutiveFailures()).isEqualTo(1);
        assertThat(retried.attempts().firstAttemptedAt())
                .isCloseTo(first.attempts().firstAttemptedAt(), within(1, ChronoUnit.MILLIS));
    }

    @Test
    @DisplayName("취소된 작업은 재시도를 예약하지 않는다")
    void keepsCancellation() {
        AiAutoCommentJobs.Work work = jobs.claimPendingJob().orElseThrow();
        jobs.cancel(work);

        assertThat(jobs.scheduleRetry(work, LocalDateTime.now(), PROVIDER_FAILURE)).isFalse();
        assertThat(storedJob().getStatus()).isEqualTo(CANCELLED);
    }

    @Test
    @DisplayName("처리 중인 작업의 정책 거절을 실패와 다른 상태로 저장하고 AI 추방으로 취소하지 않는다")
    void rejectsProcessingWork() {
        AiAutoCommentJobs.Work work = jobs.claimPendingJob().orElseThrow();

        assertThat(jobs.reject(work)).isTrue();
        repository.cancelForParticipant(work.aiParticipantId());

        assertThat(storedJob().getStatus()).isEqualTo(REJECTED);
    }

    @Test
    @DisplayName("처리 기한이 지난 작업은 응답을 받지 못한 실패로 세고 다시 선점한다")
    void reclaimsExpiredWork() {
        AiAutoCommentJobs.Work stale = jobs.claimPendingJob().orElseThrow();
        entityManager.createNativeQuery("UPDATE ai_auto_comment_jobs SET lease_until = :expiredAt WHERE id = :jobId")
                .setParameter("expiredAt", LocalDateTime.now().minusSeconds(1))
                .setParameter("jobId", jobId)
                .executeUpdate();
        entityManager.clear();

        AiAutoCommentJobs.Work recovered = jobs.claimPendingJob().orElseThrow();

        assertThat(recovered.attempts().consecutiveFailures()).isEqualTo(1);
        assertThat(List.of(jobs.fail(stale),
                jobs.scheduleRetry(stale, LocalDateTime.now(), PROVIDER_FAILURE))).containsOnly(false);
    }

    @Test
    @DisplayName("재처리한 실패 작업은 워커가 다시 선점하고 실패한 작업만 목록에 남는다")
    void reopensFailedWork() {
        jobs.fail(jobs.claimPendingJob().orElseThrow());
        entityManager.clear();
        assertThat(jobs.findFailed()).extracting(AiAutoCommentJob::getId).containsExactly(jobId);
        assertThat(jobs.countFailed()).isEqualTo(1);

        jobs.reopen(jobId);

        assertThat(jobs.countFailed()).isZero();
        assertThat(jobs.claimPendingJob().orElseThrow())
                .extracting(AiAutoCommentJobs.Work::id, AiAutoCommentJobs.Work::claimCount)
                .containsExactly(jobId, 2);
    }

    @Test
    @DisplayName("실패하지 않은 자동 댓글 작업은 재처리하지 않는다")
    void rejectsReopeningUnfailedWork() {
        assertThatThrownBy(() -> jobs.reopen(jobId))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_JOB_NOT_FAILED));
        assertThat(storedJob().getStatus()).isEqualTo(PENDING);
    }

    private AiAutoCommentJob storedJob() {
        entityManager.flush();
        entityManager.clear();
        return repository.findById(jobId).orElseThrow();
    }

    private static AiGenerationException unusableOutputFrom(AiProvider provider) {
        return new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "출력 상한에 잘림").attributedTo(provider);
    }
}
