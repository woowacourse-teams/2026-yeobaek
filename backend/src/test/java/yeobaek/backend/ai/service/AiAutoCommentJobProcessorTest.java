package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiUnusableOutputs;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.book.domain.Author;
import yeobaek.backend.book.domain.AuthorBook;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.AuthorName;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.book.repository.SentenceRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.LogCapture;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.ClubAnalyticsEvent;

@ExtendWith(MockitoExtension.class)
class AiAutoCommentJobProcessorTest {

    private static final long JOB_ID = 3L;
    private static final int CLAIM_COUNT = 1;
    private static final long AI_PARTICIPANT_ID = 4L;
    private static final long PERSONA_ID = 13L;
    private static final long CLUB_ID = 10L;
    private static final long COMMENT_ID = 6L;
    private static final long BOOK_ID = 20L;
    private static final long THIRD_SENTENCE_ID = 103L;
    private static final AiAutoCommentJobs.Work WORK = workAttempted(LocalDateTime.now(), 0);
    private static final AiGenerationOrigin ORIGIN = AiGenerationOrigin.of(AiProvider.OPENAI, "gpt-4.1-mini");
    private static final String CONTENT = "이 장면에서 여러분은 누구 편에 서고 싶나요?";

    @Mock
    private AiParticipantRepository participants;
    @Mock
    private PassageRepository passages;
    @Mock
    private SentenceRepository sentences;
    @Mock
    private AuthorBookRepository authors;
    @Mock
    private AiAutoCommentJobs jobs;
    @Mock
    private AiCommentGenerators generators;
    @Mock
    private CommentService commentService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private ApplicationEventPublisher eventPublisher;
    @Mock
    private AiUnusableOutputRecords unusableOutputs;
    @InjectMocks
    private AiAutoCommentJobProcessor processor;

    @BeforeEach
    void setUpTransaction() {
        lenient().when(transactionManager.getTransaction(any()))
                .thenAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Test
    @DisplayName("AI가 추방됐으면 외부 AI 호출 없이 작업을 취소한다")
    void cancelsWhenParticipantWasExpelled() {
        given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.empty());

        processor.process(WORK);

        verify(jobs).cancel(sameJob());
        verifyNoInteractions(generators, commentService);
    }

    @Test
    @DisplayName("AI가 추방된 작업은 요청 대신 취소 사유를 준다")
    void providesCancelReasonInsteadOfRequest() {
        given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.empty());

        assertThat(processor.requestOf(
                new AiAutoCommentJob(AI_PARTICIPANT_ID, new PassageRange(2, 3), LocalDateTime.now())))
                .isEqualTo(new AiGenerationRequest(null, null, null, "ai_expelled"));
        verifyNoInteractions(generators);
    }

    @Test
    @DisplayName("AI가 추방된 작업에 제출한 응답은 게시하지 않고 작업을 취소한다")
    void cancelsSubmissionWhenParticipantWasExpelled() {
        given(jobs.failedWork(JOB_ID)).willReturn(WORK);
        given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.empty());

        assertThat(processor.submit(JOB_ID, "응답")).isEqualTo(new AiGenerationSubmission(null, "ai_expelled"));

        verify(jobs).cancel(sameJob());
        verifyNoInteractions(generators, commentService);
    }

    @Nested
    @DisplayName("댓글 생성")
    class Generation {

        private AiParticipant participant;
        private Sentence thirdSentence;

        @BeforeEach
        void setUpRange(@Mock Club club) {
            var book = new Book(new BookTitle("자동 댓글 도서"), null, null, 3, null, null, null, null, null);
            ReflectionTestUtils.setField(book, "id", BOOK_ID);
            given(club.getBook()).willReturn(book);
            var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
            Passage previous = passage(chapter, 1, 101L, "앞 문단이다.");
            Passage second = passage(chapter, 2, 102L, "첫 문장이다.");
            Passage third = passage(chapter, 3, THIRD_SENTENCE_ID, "둘째 문장이다.");
            thirdSentence = third.getSentences().getFirst();
            var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "따뜻한 말투로 말한다");
            ReflectionTestUtils.setField(persona, "id", PERSONA_ID);
            lenient().when(club.getId()).thenReturn(CLUB_ID);
            participant = new AiParticipant(club, persona);

            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(passages.findRangeByBookId(BOOK_ID, 1, 3)).willReturn(List.of(previous, second, third));
            given(authors.findAllWithAuthorByBookIdIn(List.of(BOOK_ID)))
                    .willReturn(List.of(new AuthorBook(new Author(new AuthorName("테스트 작가")), book)));
        }

        @Test
        @DisplayName("앞 문단은 대상에서 빼고 범위의 문장에 번호를 붙여 전달한다")
        void providesNumberedRangeAndPreviousParagraph(@Mock Comment comment) {
            givenPublishable(comment);

            processor.process(WORK);

            ArgumentCaptor<AiAutoCommentPrompt> prompt = ArgumentCaptor.forClass(AiAutoCommentPrompt.class);
            verify(generators).generateAutoComment(prompt.capture(), any(), any());
            assertThat(prompt.getValue())
                    .extracting(AiAutoCommentPrompt::previousParagraph, AiAutoCommentPrompt::paragraphs,
                            AiAutoCommentPrompt::authors, AiAutoCommentPrompt::personaInstructions)
                    .containsExactly("앞 문단이다.", List.of(List.of("첫 문장이다."), List.of("둘째 문장이다.")),
                            List.of("테스트 작가"), "따뜻한 말투로 말한다");
        }

        @Test
        @DisplayName("AI가 고른 번호의 문장에 댓글을 게시하고 완료를 기록한다")
        void publishesCommentOnChosenSentence(@Mock Comment comment) {
            givenPublishable(comment);

            processor.process(WORK);

            verify(commentService).publishAiAutoComment(thirdSentence, participant, new CommentContent(CONTENT));
            verify(jobs).succeed(sameJob(), eq(COMMENT_ID), eq(ORIGIN));
            verify(eventPublisher).publishEvent(new ClubAnalyticsEvent(CLUB_ID, AnalyticsEvent.aiAutoCommentPublished(
                    CLUB_ID, THIRD_SENTENCE_ID, COMMENT_ID, PERSONA_ID, AI_PARTICIPANT_ID, JOB_ID)));
        }

        @Test
        @DisplayName("AI가 범위 밖 문장 번호를 고르면 게시하지 않고, 버린 초안을 출력 실패 기록에 남기고 다시 시도한다")
        void retriesWhenSentenceNumberIsOutOfRange() {
            given(generators.generateAutoComment(any(), any(), any())).will(generated(new AiAutoCommentDraft(3, CONTENT)));
            given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

            processor.process(WORK);

            verify(jobs).scheduleRetry(sameJob(), any(), argThat(failure ->
                    failure.getFailure() == AiGenerationFailure.UNUSABLE_OUTPUT
                            && failure.getOutput().contains("\"sentenceNumber\":3")));
            verify(unusableOutputs).recordAutoComment(eq(JOB_ID), any());
            verifyNoInteractions(commentService);
        }

        @Test
        @DisplayName("댓글이 허용 길이를 넘으면 게시하지 않고 모델 출력 실패로 다시 시도한다")
        void retriesWhenContentIsTooLong() {
            String tooLong = "가".repeat(AiAutoCommentPrompt.MAX_CONTENT_LENGTH + 1);
            given(generators.generateAutoComment(any(), any(), any())).will(generated(new AiAutoCommentDraft(1, tooLong)));
            given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

            processor.process(WORK);

            verify(jobs).scheduleRetry(sameJob(), any(), unusableOutput());
            verifyNoInteractions(commentService);
        }

        @Test
        @DisplayName("작업이 실패하면 ERROR 로그에 작업과 오류 유형을 남기고 댓글 원문은 남기지 않는다")
        void logsFailureAsError() {
            given(generators.generateAutoComment(any(), any(), any())).willThrow(
                    new AiGenerationException(AiGenerationFailure.BLOCKED_PROMPT, "막힌 요청: " + CONTENT)
                            .rejectedBy(AiRequestRejection.blockedPrompt()));
            given(jobs.fail(sameJob())).willReturn(true);

            try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                processor.process(WORK);

                var event = logs.event("aiAutoComment.process", "failure");
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(List.of(logs.field(event, "aiAutoCommentJobId"), logs.field(event, "jobStatus"),
                        logs.field(event, "errorType"), logs.field(event, "failureType"),
                        logs.field(event, "rejectionCause")))
                        .containsExactly(JOB_ID, "FAILED", "AiGenerationException", "BLOCKED_PROMPT", "POLICY_OR_INPUT");
                assertThat(logs.structuredText()).doesNotContain(CONTENT);
            }
        }

        @Nested
        @DisplayName("재시도 예약")
        class RetryScheduling {

            /**
             * 목적: 일시적인 외부 AI 실패로 자동 댓글이 달리지 않고 끝나는 것을 줄인다.
             * 방법: 재시도할 실패면 작업을 실패로 끝내지 않고 다음 시도 시각을 정해 대기로 되돌리는지 확인한다.
             * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 생성 재시도.
             */
            @Test
            @DisplayName("재시도할 실패면 작업을 실패로 끝내지 않고 다음 시도를 예약한다")
            void schedulesRetryForRetryableFailure() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NO_RESPONSE, "응답 없음"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);
                LocalDateTime before = LocalDateTime.now();

                processor.process(WORK);

                ArgumentCaptor<LocalDateTime> nextAttemptAt = ArgumentCaptor.forClass(LocalDateTime.class);
                verify(jobs).scheduleRetry(sameJob(), nextAttemptAt.capture(), any());
                assertThat(nextAttemptAt.getValue()).isAfter(before);
                verify(jobs, never()).fail(any());
            }

            @Test
            @DisplayName("재시도를 예약하면 WARN 로그에 연속 실패 수와 대기 시간을 남기고, 제공자가 알려 준 대기 시간 대신 기존 간격을 쓴다")
            void logsScheduledRetry() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(new AiGenerationException(
                        AiGenerationFailure.RATE_LIMITED, "요청 한도 초과", 429, Duration.ofSeconds(2), null));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                    processor.process(workAttempted(LocalDateTime.now(), 1));

                    var event = logs.event("aiAutoComment.process", "retry");
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "failureType"),
                            logs.field(event, "consecutiveFailures")))
                            .containsExactly("PENDING", "RATE_LIMITED", 2);
                    assertThat((Long) logs.field(event, "retryDelayMs")).isBetween(750L, 1_000L);
                }
            }

            @Test
            @DisplayName("첫 시도부터 재시도 기간이 지났으면 실패로 기록한다")
            void failsAfterRetryPeriod() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류"));
                given(jobs.fail(sameJob())).willReturn(true);

                processor.process(workAttempted(LocalDateTime.now().minusHours(4), 20));

                verify(jobs).fail(sameJob());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
            }

            @Test
            @DisplayName("재시도를 예약하기 전에 작업이 취소됐으면 취소로 기록한다")
            void logsCancellationWhenRetryCannotBeScheduled() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NOT_SENT, "연결 실패"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(false);
                given(jobs.statusOf(sameJob())).willReturn(AiAutoCommentJob.Status.CANCELLED);

                try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiAutoComment.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "cancelReason")))
                            .containsExactly("CANCELLED", "already_cancelled");
                }
                verify(jobs, never()).fail(any());
            }

            /**
             * 목적: 처리 기한이 지나 다른 처리가 이어받은 작업을, 늦게 끝난 처리의 실패가 재시도 대기로 되돌리지 않게 한다.
             * 방법: 재시도 예약이 거절된 작업이 아직 처리 중이면, 실패를 기록하지 않고 그 이유를 로그에 남기는지 확인한다.
             * 근거: backend/docs/비기능_요구사항.md의 AI 생성 중단 복구.
             */
            @Test
            @DisplayName("다른 처리가 이어받은 작업이면 늦게 끝난 처리의 실패를 기록하지 않는다")
            void ignoresFailureOfSupersededWork() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NOT_SENT, "연결 실패"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(false);
                given(jobs.statusOf(sameJob())).willReturn(AiAutoCommentJob.Status.PROCESSING);

                try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiAutoComment.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "skipReason")))
                            .containsExactly("PROCESSING", "superseded");
                }
                verify(jobs, never()).fail(any());
            }
        }

        @Nested
        @DisplayName("정책 거절")
        class Rejection {

            /**
             * 목적: 관리자 대응이 필요한 실패만 FAILED로 남겨, FAILED 수로 대응이 필요한 작업을 알 수 있게 한다.
             * 방법: 외부 AI의 정책 거절은 다시 시도하지 않고 FAILED가 아닌 REJECTED로 끝내는지 확인한다.
             * 근거: backend/docs/로깅_가이드.md의 AI 답변 작업 로그.
             */
            @Test
            @DisplayName("외부 AI가 정책 위반으로 거절하면 다시 시도하지 않고 거절로 기록한다")
            void rejectsRefusedGenerationWithoutRetry() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.REFUSED, "정책 위반", 403, null));
                given(jobs.reject(sameJob())).willReturn(true);

                processor.process(WORK);

                verify(jobs).reject(sameJob());
                verify(jobs, never()).fail(any());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
                verifyNoInteractions(commentService);
            }

            @Test
            @DisplayName("거절은 실패가 아니므로 INFO 로그에 거절 결과와 실패 분류를 남긴다")
            void logsRejectionAsInfo() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.REFUSED, "모델 거절"));
                given(jobs.reject(sameJob())).willReturn(true);

                try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiAutoComment.process", "rejected");
                    assertThat(event.getLevel()).isEqualTo(Level.INFO);
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "failureType")))
                            .containsExactly("REJECTED", "REFUSED");
                }
            }

            @Test
            @DisplayName("모든 제공자를 쓸 수 없으면 다시 시도하지 않고 관리자 대응을 위해 바로 실패로 기록한다")
            void failsImmediatelyWhenNoProviderIsAvailable() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NO_PROVIDER, "사용할 수 있는 AI 제공자가 없습니다."));
                given(jobs.fail(sameJob())).willReturn(true);

                processor.process(WORK);

                verify(jobs).fail(sameJob());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
                verify(jobs, never()).reject(any());
            }

            @Test
            @DisplayName("한도 소진처럼 제공자 계정 문제면 끊긴 제공자 대신 다음 제공자로 다시 시도한다")
            void retriesAccountFailureOnNextProvider() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.QUOTA_EXCEEDED, "크레딧 소진", 429, null));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                processor.process(WORK);

                verify(jobs).scheduleRetry(sameJob(), any(), any());
                verify(jobs, never()).fail(any());
            }

            @Test
            @DisplayName("다른 처리가 이어받은 작업이면 늦게 끝난 처리의 거절을 기록하지 않는다")
            void ignoresRejectionOfSupersededWork() {
                given(generators.generateAutoComment(any(), any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.REFUSED, "모델 거절"));
                given(jobs.reject(sameJob())).willReturn(false);
                given(jobs.statusOf(sameJob())).willReturn(AiAutoCommentJob.Status.PROCESSING);

                try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiAutoComment.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "skipReason")))
                            .containsExactly("PROCESSING", "superseded");
                }
                verify(jobs, never()).fail(any());
            }
        }

        /**
         * 목적: 외부 AI 호출 중 AI가 추방돼 취소된 작업의 댓글이 게시되는 것을 방지한다.
         * 방법: 생성 응답 뒤 작업이 처리 중이 아니면 댓글 저장과 완료 기록이 생기지 않는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 게시 중 취소.
         */
        @Test
        @DisplayName("생성 도중 작업이 취소됐으면 댓글을 게시하지 않는다")
        void skipsPublicationOfCancelledJob() {
            given(generators.generateAutoComment(any(), any(), any())).will(generated(new AiAutoCommentDraft(2, CONTENT)));
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
            given(jobs.lockForPublication(sameJob())).willReturn(AiAutoCommentJob.Status.CANCELLED);

            processor.process(WORK);

            verifyNoInteractions(commentService);
            verify(jobs, never()).succeed(any(), any(), any());
            verify(jobs, never()).fail(sameJob());
        }

        @Test
        @DisplayName("같은 작업을 맡았던 다른 처리가 거절로 끝냈어도 생성한 댓글을 게시한다")
        void publishesCommentOfJobRejectedByAnotherClaim(@Mock Comment comment) {
            givenPublishable(comment, AiAutoCommentJob.Status.REJECTED);

            processor.process(WORK);

            verify(jobs).succeed(sameJob(), eq(COMMENT_ID), eq(ORIGIN));
        }

        @Test
        @DisplayName("같은 작업을 맡았던 다른 처리가 먼저 게시했으면 생성한 댓글을 게시하지 않는다")
        void skipsJobPublishedByAnotherClaim() {
            given(generators.generateAutoComment(any(), any(), any())).will(generated(new AiAutoCommentDraft(2, CONTENT)));
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(jobs.lockForPublication(sameJob())).willReturn(AiAutoCommentJob.Status.SUCCEEDED);

            try (var logs = new LogCapture(AiAutoCommentJobProcessor.class.getName())) {
                processor.process(WORK);

                var event = logs.event("aiAutoComment.process", "success");
                assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "skipReason")))
                        .containsExactly("SUCCEEDED", "already_published");
            }
            verifyNoInteractions(commentService);
            verify(jobs, never()).succeed(any(), any(), any());
        }

        @Test
        @DisplayName("관리자에게 워커와 같은 프롬프트를 제공자와 무관한 지시문·입력·출력 형식으로 준다")
        void providesProviderNeutralRequestToAdmin() {
            AiGenerationRequest request = processor.requestOf(
                    new AiAutoCommentJob(AI_PARTICIPANT_ID, new PassageRange(2, 3), LocalDateTime.now()));

            assertThat(request.instructions()).contains("독자들이 곧 읽을 본문에 댓글을 하나 남기세요");
            assertThat(request.input()).contains("[1] 첫 문장이다.", "[2] 둘째 문장이다.");
            assertThat(request.outputFormat()).contains("\"sentenceNumber\"", "\"content\"");
            assertThat(request.isCancelled()).isFalse();
            verifyNoInteractions(generators);
        }

        /**
         * 목적: 재시도로 풀 수 없는 실패도 관리자가 다른 AI 서비스로 만든 자동 댓글을 게시해 끝낼 수 있게 한다.
         * 방법: 실패한 작업에 제출한 응답 원문을 워커와 같은 해석·검증·게시 경로로 처리하는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 최종 실패 관리자 대응.
         */
        @Test
        @DisplayName("실패한 작업에 제출한 응답의 문장 번호에 댓글을 게시하고 완료를 기록한다")
        void publishesSubmittedResponse(@Mock Comment comment) {
            String responseText = "{\"sentenceNumber\":2,\"content\":\"" + CONTENT + "\"}";
            given(jobs.failedWork(JOB_ID)).willReturn(WORK);
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(jobs.lockForPublication(sameJob())).willReturn(AiAutoCommentJob.Status.FAILED);
            given(sentences.findById(THIRD_SENTENCE_ID)).willReturn(Optional.of(thirdSentence));
            given(commentService.publishAiAutoComment(thirdSentence, participant, new CommentContent(CONTENT)))
                    .willReturn(comment);
            given(comment.getId()).willReturn(COMMENT_ID);

            assertThat(processor.submit(JOB_ID, responseText)).isEqualTo(new AiGenerationSubmission(COMMENT_ID, null));

            verify(jobs).succeed(sameJob(), eq(COMMENT_ID), eq(AiGenerationOrigin.ADMIN));
        }

        @Test
        @DisplayName("제출한 응답의 문장 번호가 범위 밖이면 게시하지 않고 요청 오류로 거절한다")
        void rejectsSubmittedSentenceNumberOutOfRange() {
            given(jobs.failedWork(JOB_ID)).willReturn(WORK);
            String outOfRange = "{\"sentenceNumber\":3,\"content\":\"" + CONTENT + "\"}";

            assertThatThrownBy(() -> processor.submit(JOB_ID, outOfRange))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_RESPONSE_INVALID));
            verifyNoInteractions(commentService);
            verify(jobs, never()).succeed(any(), any(), any());
        }

        private void givenPublishable(Comment comment) {
            givenPublishable(comment, AiAutoCommentJob.Status.PROCESSING);
        }

        private void givenPublishable(Comment comment, AiAutoCommentJob.Status lockedStatus) {
            given(generators.generateAutoComment(any(), any(), any())).will(generated(new AiAutoCommentDraft(2, CONTENT)));
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(jobs.lockForPublication(sameJob())).willReturn(lockedStatus);
            given(sentences.findById(THIRD_SENTENCE_ID)).willReturn(Optional.of(thirdSentence));
            given(commentService.publishAiAutoComment(thirdSentence, participant, new CommentContent(CONTENT)))
                    .willReturn(comment);
            given(comment.getId()).willReturn(COMMENT_ID);
        }
    }

    private static AiAutoCommentJobs.Work workAttempted(LocalDateTime firstAttemptedAt, int failures) {
        return new AiAutoCommentJobs.Work(JOB_ID, CLAIM_COUNT, AI_PARTICIPANT_ID, new PassageRange(2, 3),
                new AiGenerationAttempts(firstAttemptedAt, failures, AiUnusableOutputs.NONE));
    }

    private static Answer<AiCommentGenerators.Generated<?>> generated(AiAutoCommentDraft draft) {
        return invocation -> {
            Function<AiAutoCommentDraft, ?> validate = invocation.getArgument(2);
            return new AiCommentGenerators.Generated<>(validate.apply(draft), ORIGIN);
        };
    }

    private static AiGenerationException unusableOutput() {
        return argThat(failure -> failure.getFailure() == AiGenerationFailure.UNUSABLE_OUTPUT);
    }

    private static AiAutoCommentJobs.Work sameJob() {
        return argThat(work -> work.id() == JOB_ID && work.claimCount() == CLAIM_COUNT);
    }

    private Passage passage(Chapter chapter, int sequence, long sentenceId, String content) {
        var passage = new Passage(chapter, sequence, List.of(new SentenceContent(content)));
        ReflectionTestUtils.setField(passage.getSentences().getFirst(), "id", sentenceId);
        return passage;
    }
}
