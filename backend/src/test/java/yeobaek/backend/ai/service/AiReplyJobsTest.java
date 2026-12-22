package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.CANCELLED;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.FAILED;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.PENDING;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.PROCESSING;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.REJECTED;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.SUCCEEDED;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.domain.AiUnusableOutputs;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.IntegrationTest;
import yeobaek.backend.support.LogCapture;
import yeobaek.backend.support.NotFoundException;

class AiReplyJobsTest extends IntegrationTest {

    private static final AiGenerationException PROVIDER_FAILURE =
            new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류");
    private static final AiGenerationOrigin ORIGIN = AiGenerationOrigin.of(AiProvider.OPENAI, "gpt-4.1-mini");

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiReplyJobs jobs;
    @Autowired
    private AiReplyJobRepository repository;

    private Club club;
    private Member writer;
    private AiParticipant participant;
    private ClubMember membership;
    private Sentence sentence;
    private Comment question;

    @BeforeEach
    void setUp() {
        var book = new Book(new BookTitle("AI 작업 테스트 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문할 문장")));
        entityManager.persist(passage);
        club = new Club(new ClubName("독서 모임"), book, new JoinCode("AIJOB1"));
        entityManager.persist(club);
        writer = new Member(new Nickname("질문한 회원"));
        entityManager.persist(writer);
        membership = new ClubMember(writer, club);
        entityManager.persist(membership);
        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다");
        entityManager.persist(persona);
        participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        sentence = passage.getSentences().getFirst();
        question = Comment.question(membership, sentence, new CommentContent("어떤 의미인가요?"),
                participant);
        entityManager.persist(question);
    }

    @Nested
    @DisplayName("답변 작업 등록")
    class Registration {

        @Test
        @DisplayName("질문과 대상 AI를 대기 작업으로 저장한다")
        void savesPendingWorkForTheQuestion() {
            Long jobId = enqueueQuestion();

            assertThat(storedJob(jobId))
                    .extracting(AiReplyJob::getQuestionCommentId, AiReplyJob::getAiParticipantId, AiReplyJob::getStatus)
                    .containsExactly(question.getId(), participant.getId(), PENDING);
        }

        /**
         * 목적: 같은 질문에 답변 작업이 중복 등록되는 것을 방지한다.
         * 방법: 동일한 질문으로 두 작업을 등록하면 실제 MySQL 유일 제약이 거절하는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 작업 처리.
         */
        @Test
        @DisplayName("같은 질문에는 답변 작업을 한 건만 등록할 수 있다")
        void rejectsDuplicateWorkForTheQuestion() {
            enqueueQuestion();

            assertThatThrownBy(() -> {
                jobs.enqueue(club.getId(), question.getId(), writer.getId(), participant.getId());
                entityManager.flush();
            }).isInstanceOf(DataIntegrityViolationException.class);
        }
    }

    @Nested
    @DisplayName("대기 작업 선점")
    class Claiming {

        @Test
        @DisplayName("선점한 작업의 질문과 대상 AI를 반환하고 처리 중으로 저장한다")
        void claimsPendingWork() {
            Long jobId = enqueueQuestion();

            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

            assertThat(work)
                    .extracting(AiReplyJobs.Work::id, AiReplyJobs.Work::questionCommentId,
                            AiReplyJobs.Work::aiParticipantId, w -> w.attempts().consecutiveFailures())
                    .containsExactly(jobId, question.getId(), participant.getId(), 0);
            assertThat(storedJob(jobId).getStatus()).isEqualTo(PROCESSING);
        }

        @Test
        @DisplayName("대기 작업이 없으면 선점 결과가 비어 있다")
        void returnsEmptyWhenNoWorkIsPending() {
            assertThat(jobs.claimPendingJob()).isEmpty();
        }

        /**
         * 목적: 이미 시작한 답변 작업이 다시 실행되는 것을 방지한다.
         * 방법: 처리 중으로 저장된 작업을 다음 선점에서 가져오지 않는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 작업 처리.
         */
        @Test
        @DisplayName("처리 중인 작업은 다시 선점하지 않는다")
        void excludesProcessingWork() {
            enqueueQuestion();
            jobs.claimPendingJob().orElseThrow();

            assertThat(jobs.claimPendingJob()).isEmpty();
        }
    }

    @Nested
    @DisplayName("게시 가능한 작업 확인")
    class PublicationEligibility {

        @Test
        @DisplayName("잠근 작업이 처리 중이면 게시할 수 있다")
        void allowsProcessingWork() {
            enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

            assertThat(jobs.lockForPublication(work)).isEqualTo(PROCESSING);
        }

        @Test
        @DisplayName("잠근 작업이 취소됐으면 게시할 수 없다")
        void rejectsCancelledWork() {
            enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            jobs.cancel(work);

            assertThat(jobs.lockForPublication(work)).isEqualTo(CANCELLED);
        }
    }

    @Nested
    @DisplayName("질문 삭제와 작업 취소")
    class Cancellation {

        @Test
        @DisplayName("질문 ID로 대기 작업을 취소한다")
        void cancelsPendingWork() {
            Long jobId = enqueueQuestion();

            jobs.cancelForQuestion(question.getId());

            assertThat(storedJob(jobId).getStatus()).isEqualTo(CANCELLED);
        }

        @Test
        @DisplayName("질문 ID로 처리 중인 작업도 취소한다")
        void cancelsProcessingWork() {
            Long jobId = enqueueQuestion();
            jobs.claimPendingJob().orElseThrow();

            jobs.cancelForQuestion(question.getId());

            assertThat(storedJob(jobId).getStatus()).isEqualTo(CANCELLED);
        }

        @Test
        @DisplayName("질문 ID로 생성에 실패한 작업도 취소한다")
        void cancelsFailedWork() {
            Long jobId = enqueueQuestion();
            jobs.fail(jobs.claimPendingJob().orElseThrow());

            jobs.cancelForQuestion(question.getId());

            assertThat(storedJob(jobId).getStatus()).isEqualTo(CANCELLED);
        }

        @Test
        @DisplayName("이미 게시를 마친 답변 작업은 질문 ID로 취소해도 완료 상태를 유지한다")
        void retainsSucceededWork() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            Comment reply = Comment.aiReply(question, participant, new CommentContent("함께 생각해 봅시다."));
            entityManager.persist(reply);
            jobs.succeed(work, reply.getId(), ORIGIN);

            jobs.cancelForQuestion(question.getId());

            assertThat(storedJob(jobId).getStatus()).isEqualTo(SUCCEEDED);
        }

    }

    @Nested
    @DisplayName("생성 실패 기록")
    class Failure {

        @Test
        @DisplayName("처리 중인 작업의 생성 실패를 저장한다")
        void failsProcessingWork() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

            jobs.fail(work);

            assertThat(storedJob(jobId).getStatus()).isEqualTo(FAILED);
        }

        /**
         * 목적: 질문 삭제나 AI 추방으로 취소된 작업 상태를 늦은 실패 처리로 덮어쓰지 않는다.
         * 방법: 취소된 작업에 실패 처리를 실행한 뒤 DB의 취소 상태를 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 게시 중 취소.
         */
        @Test
        @DisplayName("취소 뒤 도착한 생성 실패는 취소 상태를 유지한다")
        void retainsCancellationAfterLateFailure() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            jobs.cancel(work);

            jobs.fail(work);

            assertThat(storedJob(jobId).getStatus()).isEqualTo(CANCELLED);
        }
    }

    @Nested
    @DisplayName("관리자 대응")
    class AdminHandling {

        @Test
        @DisplayName("실패한 작업만 목록과 지표 수에 포함한다")
        void findsOnlyFailedWork() {
            Long failedId = enqueueQuestion();
            jobs.fail(jobs.claimPendingJob().orElseThrow());
            enqueueAnotherQuestion();
            jobs.reject(jobs.claimPendingJob().orElseThrow());

            assertThat(jobs.findFailed()).extracting(AiReplyJob::getId).containsExactly(failedId);
            assertThat(jobs.countFailed()).isEqualTo(1);
        }

        @Test
        @DisplayName("재처리한 실패 작업은 워커가 다시 선점한다")
        void reopensFailedWorkForWorker() {
            Long jobId = enqueueQuestion();
            jobs.fail(jobs.claimPendingJob().orElseThrow());
            entityManager.clear();

            jobs.reopen(jobId);

            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            assertThat(work)
                    .extracting(AiReplyJobs.Work::id, AiReplyJobs.Work::claimCount,
                            w -> w.attempts().consecutiveFailures())
                    .containsExactly(jobId, 2, 0);
        }

        /**
         * 목적: 관리자가 재처리한 작업을 늦게 끝난 이전 처리의 실패가 덮어써 다시 실패로 남지 않게 한다.
         * 방법: 재처리 뒤 새로 선점된 작업에 이전 선점 차례의 실패 기록이 반영되지 않는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 최종 실패 관리자 대응.
         */
        @Test
        @DisplayName("재처리 전 처리의 늦은 실패는 재처리한 작업에 반영하지 않는다")
        void ignoresLateFailureOfPreviousClaim() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work previous = jobs.claimPendingJob().orElseThrow();
            jobs.fail(previous);
            entityManager.clear();
            jobs.reopen(jobId);
            jobs.claimPendingJob().orElseThrow();

            assertThat(jobs.fail(previous)).isFalse();
            assertThat(storedJob(jobId).getStatus()).isEqualTo(PROCESSING);
        }

        @Test
        @DisplayName("실패하지 않은 작업은 재처리하지 않는다")
        void rejectsReopeningUnfailedWork() {
            Long jobId = enqueueQuestion();

            assertThatThrownBy(() -> jobs.reopen(jobId))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_JOB_NOT_FAILED));
            assertThat(storedJob(jobId).getStatus()).isEqualTo(PENDING);
        }

        @Test
        @DisplayName("없는 작업은 재처리하지 않는다")
        void rejectsMissingWork() {
            assertThatThrownBy(() -> jobs.reopen(Long.MAX_VALUE))
                    .isInstanceOfSatisfying(NotFoundException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_REPLY_JOB_NOT_FOUND));
        }
    }

    @Nested
    @DisplayName("정책 거절 기록")
    class Rejection {

        @Test
        @DisplayName("처리 중인 작업의 정책 거절을 실패와 다른 상태로 저장한다")
        void rejectsProcessingWork() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

            assertThat(jobs.reject(work)).isTrue();

            assertThat(storedJob(jobId).getStatus()).isEqualTo(REJECTED);
        }

        @Test
        @DisplayName("거절로 끝난 작업은 질문을 삭제해도 거절 상태를 유지한다")
        void retainsRejectionWhenQuestionIsDeleted() {
            Long jobId = enqueueQuestion();
            jobs.reject(jobs.claimPendingJob().orElseThrow());

            jobs.cancelForQuestion(question.getId());

            assertThat(storedJob(jobId).getStatus()).isEqualTo(REJECTED);
        }

        @Test
        @DisplayName("작업을 이어받은 뒤에는 먼저 선점한 처리의 거절을 반영하지 않는다")
        void ignoresRejectionOfStaleWork() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work stale = jobs.claimPendingJob().orElseThrow();
            expireLease(jobId);
            jobs.claimPendingJob().orElseThrow();

            assertThat(jobs.reject(stale)).isFalse();
            assertThat(storedJob(jobId).getStatus()).isEqualTo(PROCESSING);
        }

        /**
         * 목적: 두 처리가 같은 작업을 생성했을 때, 이어받은 처리가 거절돼도 먼저 선점한 처리가 만든 답변을 버리지 않는다.
         * 방법: 이어받은 처리가 거절을 기록한 뒤, 먼저 선점한 처리가 답변을 게시할 수 있는지 확인한다.
         * 근거: docs/API.md의 AI 답변 기다리기 AI_REPLY_REJECTED.
         */
        @Test
        @DisplayName("이어받은 처리가 거절해도 먼저 선점한 처리가 성공한 답변은 게시한다")
        void publishesStaleSuccessAfterCurrentRejection() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work stale = jobs.claimPendingJob().orElseThrow();
            expireLease(jobId);
            jobs.reject(jobs.claimPendingJob().orElseThrow());

            assertThat(jobs.lockForPublication(stale)).isEqualTo(REJECTED);
            Comment reply = Comment.aiReply(question, participant, new CommentContent("함께 생각해 봅시다."));
            entityManager.persist(reply);
            jobs.succeed(stale, reply.getId(), ORIGIN);

            assertThat(storedJob(jobId))
                    .extracting(AiReplyJob::getStatus, AiReplyJob::getReplyCommentId)
                    .containsExactly(SUCCEEDED, reply.getId());
        }
    }

    @Nested
    @DisplayName("생성 실패 재시도")
    class RetryScheduling {

        @Test
        @DisplayName("재시도를 예약하면 대기로 되돌리고 연속 실패 수를 늘린다")
        void returnsWorkToPending() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            LocalDateTime nextAttemptAt = LocalDateTime.now().plusMinutes(1);

            assertThat(jobs.scheduleRetry(work, nextAttemptAt, PROVIDER_FAILURE)).isTrue();

            assertThat(storedJob(jobId))
                    .extracting(AiReplyJob::getStatus, AiReplyJob::getConsecutiveFailures)
                    .containsExactly(PENDING, 1);
        }

        /**
         * 목적: 재시도를 기다리는 동안 생성 스레드를 붙잡지 않고 다른 질문의 답변을 먼저 처리한다.
         * 방법: 다음 시도 시각이 오지 않은 작업은 선점하지 않는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 생성 재시도.
         */
        @Test
        @DisplayName("다음 시도 시각이 오지 않은 작업은 선점하지 않는다")
        void skipsWorkBeforeNextAttemptTime() {
            enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            jobs.scheduleRetry(work, LocalDateTime.now().plusMinutes(1), PROVIDER_FAILURE);
            entityManager.clear();

            assertThat(jobs.claimPendingJob()).isEmpty();
        }

        @Test
        @DisplayName("다음 시도 시각이 지난 작업은 첫 시도 시각을 유지하고 연속 실패 수를 이어 받아 다시 선점한다")
        void keepsAttemptHistory() {
            enqueueQuestion();
            AiReplyJobs.Work first = jobs.claimPendingJob().orElseThrow();
            jobs.scheduleRetry(first, LocalDateTime.now().minusSeconds(1), PROVIDER_FAILURE);
            entityManager.clear();

            AiReplyJobs.Work retried = jobs.claimPendingJob().orElseThrow();

            assertThat(retried.attempts().consecutiveFailures()).isEqualTo(1);
            assertThat(retried.attempts().firstAttemptedAt())
                    .isCloseTo(first.attempts().firstAttemptedAt(), within(1, ChronoUnit.MILLIS));
        }

        @Test
        @DisplayName("모델 출력 실패로 예약한 재시도만 그 출력을 낸 제공자의 실패 수를 늘리고, 재처리하면 처음부터 다시 센다")
        void countsUnusableOutputPerProvider() {
            Long jobId = enqueueQuestion();
            jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                    unusableOutputFrom(AiProvider.OPENAI));
            entityManager.clear();
            jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                    PROVIDER_FAILURE);
            entityManager.clear();
            jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                    unusableOutputFrom(AiProvider.ANTHROPIC));
            entityManager.clear();

            AiReplyJobs.Work retried = jobs.claimPendingJob().orElseThrow();
            assertThat(retried.attempts().consecutiveFailures()).isEqualTo(3);
            assertThat(retried.attempts().unusableOutputs()).isEqualTo(new AiUnusableOutputs(
                    Map.of(AiProvider.OPENAI, 1, AiProvider.ANTHROPIC, 1)));

            jobs.fail(retried);
            entityManager.clear();
            jobs.reopen(jobId);
            assertThat(jobs.claimPendingJob().orElseThrow().attempts().unusableOutputs()).isEqualTo(AiUnusableOutputs.NONE);
        }

        /**
         * 목적: 한 작업의 입력만 거부될 때 그 작업이 제공자를 번갈아 끊으며 다른 생성까지 막지 않게 한다.
         * 방법: 거부된 요청으로 예약한 재시도도 그 제공자를 쓸 수 있는 횟수에서 빼는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
         */
        @Test
        @DisplayName("거부된 요청도 그 제공자의 실패로 세어 다음 시도에 이어 준다")
        void countsRejectedRequestAgainstProvider() {
            enqueueQuestion();
            jobs.scheduleRetry(jobs.claimPendingJob().orElseThrow(), LocalDateTime.now().minusSeconds(1),
                    new AiGenerationException(AiGenerationFailure.INVALID_REQUEST, "요청 거부")
                            .attributedTo(AiProvider.OPENAI));
            entityManager.clear();

            assertThat(jobs.claimPendingJob().orElseThrow().attempts().unusableOutputs())
                    .isEqualTo(new AiUnusableOutputs(Map.of(AiProvider.OPENAI, 1)));
        }

        @Test
        @DisplayName("취소된 작업은 재시도를 예약하지 않는다")
        void keepsCancellation() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
            jobs.cancel(work);

            assertThat(jobs.scheduleRetry(work, LocalDateTime.now(), PROVIDER_FAILURE)).isFalse();
            assertThat(storedJob(jobId).getStatus()).isEqualTo(CANCELLED);
        }
    }

    @Nested
    @DisplayName("멈춘 처리의 복구")
    class Recovery {

        @Test
        @DisplayName("처리 기한이 남은 작업은 다시 선점하지 않는다")
        void keepsWorkWithinLease() {
            enqueueQuestion();
            jobs.claimPendingJob().orElseThrow();
            entityManager.flush();
            entityManager.clear();

            assertThat(jobs.claimPendingJob()).isEmpty();
        }

        /**
         * 목적: 처리하던 서버가 멈춰도 그 작업을 처리 중으로 영원히 남기지 않고 다른 처리가 이어받게 한다.
         * 방법: 처리 기한이 지난 처리 중 작업을 다시 선점하고, 응답을 받지 못한 실패로 세는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 중단 복구.
         */
        @Test
        @DisplayName("처리 기한이 지난 작업은 응답을 받지 못한 실패로 세고 다시 선점한다")
        void reclaimsExpiredWork() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work stopped = jobs.claimPendingJob().orElseThrow();
            expireLease(jobId);

            try (var logs = new LogCapture(AiReplyJobs.class.getName())) {
                AiReplyJobs.Work recovered = jobs.claimPendingJob().orElseThrow();

                var event = logs.event("aiReply.recoverExpiredJob", "recovered");
                assertThat(List.of(logs.field(event, "aiReplyJobId"), logs.field(event, "recoveries"),
                        logs.field(event, "consecutiveFailures"))).containsExactly(jobId, 1, 1);
                assertThat(recovered)
                        .extracting(AiReplyJobs.Work::id, AiReplyJobs.Work::claimCount)
                        .containsExactly(jobId, stopped.claimCount() + 1);
                assertThat(recovered.attempts().consecutiveFailures()).isEqualTo(1);
            }
        }

        /**
         * 목적: 멈춘 줄 알았던 처리가 뒤늦게 실패해도, 작업을 이어받은 처리의 진행을 뒤집지 않게 한다.
         * 방법: 처리 기한이 지나 다른 처리가 선점한 뒤, 먼저 선점한 처리로 실패와 재시도 예약을 기록해 본다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 중단 복구.
         */
        @Test
        @DisplayName("작업을 이어받은 뒤에는 먼저 선점한 처리의 실패를 반영하지 않는다")
        void ignoresFailureOfStaleWork() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work stale = jobs.claimPendingJob().orElseThrow();
            expireLease(jobId);
            jobs.claimPendingJob().orElseThrow();

            assertThat(List.of(jobs.fail(stale),
                    jobs.scheduleRetry(stale, LocalDateTime.now(), PROVIDER_FAILURE))).containsOnly(false);
            assertThat(storedJob(jobId).getStatus()).isEqualTo(PROCESSING);
        }

        /**
         * 목적: 두 처리가 같은 작업을 생성했을 때, 이어받은 처리가 실패해도 먼저 선점한 처리가 만든 답변을 버리지 않는다.
         * 방법: 이어받은 처리가 실패를 기록한 뒤, 먼저 선점한 처리가 답변을 게시할 수 있는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 중단 복구.
         */
        @Test
        @DisplayName("이어받은 처리가 실패해도 먼저 선점한 처리가 성공한 답변은 게시한다")
        void publishesStaleSuccessAfterCurrentFailure() {
            Long jobId = enqueueQuestion();
            AiReplyJobs.Work stale = jobs.claimPendingJob().orElseThrow();
            expireLease(jobId);
            AiReplyJobs.Work current = jobs.claimPendingJob().orElseThrow();
            jobs.fail(current);

            assertThat(jobs.lockForPublication(stale)).isEqualTo(FAILED);
            Comment reply = Comment.aiReply(question, participant, new CommentContent("함께 생각해 봅시다."));
            entityManager.persist(reply);
            jobs.succeed(stale, reply.getId(), ORIGIN);

            assertThat(storedJob(jobId).getStatus()).isEqualTo(SUCCEEDED);
        }

        @Test
        @DisplayName("재시도 기간이 지난 멈춘 작업은 실패로 끝내고 다음 대기 작업을 선점한다")
        void failsExpiredWorkAfterRetryPeriod() {
            Long stoppedJobId = enqueueQuestion();
            jobs.claimPendingJob().orElseThrow();
            entityManager.createNativeQuery("""
                    UPDATE ai_reply_jobs SET first_attempted_at = :firstAttemptedAt WHERE id = :jobId
                    """)
                    .setParameter("firstAttemptedAt", LocalDateTime.now().minusHours(4))
                    .setParameter("jobId", stoppedJobId)
                    .executeUpdate();
            expireLease(stoppedJobId);
            Long nextJobId = enqueueAnotherQuestion();

            try (var logs = new LogCapture(AiReplyJobs.class.getName())) {
                AiReplyJobs.Work claimed = jobs.claimPendingJob().orElseThrow();

                var event = logs.event("aiReply.recoverExpiredJob", "failure");
                assertThat(List.of(logs.field(event, "aiReplyJobId"), logs.field(event, "jobStatus")))
                        .containsExactly(stoppedJobId, "FAILED");
                assertThat(claimed.id()).isEqualTo(nextJobId);
            }
            assertThat(storedJob(stoppedJobId).getStatus()).isEqualTo(FAILED);
        }
    }

    private Long enqueueQuestion() {
        jobs.enqueue(club.getId(), question.getId(), writer.getId(), participant.getId());
        return repository.findAllByQuestionCommentIdIn(List.of(question.getId())).getFirst().getId();
    }

    private Long enqueueAnotherQuestion() {
        var another = Comment.question(membership, sentence, new CommentContent("다른 질문입니다."), participant);
        entityManager.persist(another);
        jobs.enqueue(club.getId(), another.getId(), writer.getId(), participant.getId());
        return repository.findAllByQuestionCommentIdIn(List.of(another.getId())).getFirst().getId();
    }

    private void expireLease(Long jobId) {
        entityManager.createNativeQuery("UPDATE ai_reply_jobs SET lease_until = :expiredAt WHERE id = :jobId")
                .setParameter("expiredAt", LocalDateTime.now().minusSeconds(1))
                .setParameter("jobId", jobId)
                .executeUpdate();
        entityManager.clear();
    }

    private AiReplyJob storedJob(Long jobId) {
        entityManager.flush();
        entityManager.clear();
        return repository.findById(jobId).orElseThrow();
    }

    private static AiGenerationException unusableOutputFrom(AiProvider provider) {
        return new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "출력 상한에 잘림").attributedTo(provider);
    }
}
