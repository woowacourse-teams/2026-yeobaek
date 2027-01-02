package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyLong;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiReplyJob;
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
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.LogCapture;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.ClubAnalyticsEvent;

@ExtendWith(MockitoExtension.class)
class AiReplyJobProcessorTest {

    private static final long JOB_ID = 3L;
    private static final int CLAIM_COUNT = 1;
    private static final long AI_PARTICIPANT_ID = 4L;
    private static final long PERSONA_ID = 13L;
    private static final long CLUB_ID = 10L;
    private static final long QUESTION_COMMENT_ID = 5L;
    private static final long SENTENCE_ID = 100L;
    private static final long REPLY_COMMENT_ID = 6L;
    private static final long BOOK_ID = 20L;
    private static final int PREVIOUS_PASSAGE_SEQUENCE = 1;
    private static final int QUESTION_PASSAGE_SEQUENCE = 2;
    private static final int NEXT_PASSAGE_SEQUENCE = 3;
    private static final AiReplyJobs.Work WORK = workAttempted(LocalDateTime.now(), 0);
    private static final CommentContent ANSWER = new CommentContent("함께 생각해 봅시다.");
    private static final AiCommentGenerators.Generated<CommentContent> GENERATED = new AiCommentGenerators.Generated<>(
            ANSWER, AiGenerationOrigin.of(AiProvider.OPENAI, "gpt-4.1-mini"));

    @Mock
    private AiParticipantRepository participants;
    @Mock
    private CommentRepository comments;
    @Mock
    private PassageRepository passages;
    @Mock
    private AuthorBookRepository authors;
    @Mock
    private AiReplyJobs jobs;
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
    private AiReplyJobProcessor processor;

    @BeforeEach
    void setUpTransaction() {
        lenient().when(transactionManager.getTransaction(any()))
                .thenAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Nested
    @DisplayName("답변 대상 확인")
    class Answerability {

        @Test
        @DisplayName("질문이 삭제됐으면 외부 AI 호출 없이 작업을 취소한다")
        void cancelsWhenQuestionWasDeleted(@Mock AiParticipant participant) {
            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.empty());

            processor.process(WORK);

            verify(jobs).cancel(sameJob());
            verifyNoInteractions(generators, commentService);
        }

        @Test
        @DisplayName("AI가 추방됐으면 외부 AI 호출 없이 작업을 취소한다")
        void cancelsWhenParticipantWasExpelled(@Mock Comment question) {
            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));

            processor.process(WORK);

            verify(jobs).cancel(sameJob());
            verifyNoInteractions(generators, commentService);
        }
    }

    @Nested
    @DisplayName("답변 생성")
    class Generation {

        @Mock
        private Comment question;
        private AiParticipant participant;

        @BeforeEach
        void setUpQuestion(@Mock Club club) {
            var book = new Book(new BookTitle("문맥을 읽는 책"), null, null, 3, null, null, null, null, null);
            ReflectionTestUtils.setField(book, "id", BOOK_ID);
            var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
            Passage previous = passage(chapter, PREVIOUS_PASSAGE_SEQUENCE, "앞 문단");
            Passage current = passage(chapter, QUESTION_PASSAGE_SEQUENCE, "질문 대상 문장");
            Passage next = passage(chapter, NEXT_PASSAGE_SEQUENCE, "뒤 문단");
            var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "따뜻한 말투로 답한다");
            ReflectionTestUtils.setField(persona, "id", PERSONA_ID);
            ReflectionTestUtils.setField(current.getSentences().getFirst(), "id", SENTENCE_ID);
            lenient().when(club.getId()).thenReturn(CLUB_ID);
            participant = new AiParticipant(club, persona);

            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
            given(question.getSentence()).willReturn(current.getSentences().getFirst());
            given(question.getContent()).willReturn("이 문장은 어떤 의미인가요?");
            given(passages.findRangeByBookId(BOOK_ID, PREVIOUS_PASSAGE_SEQUENCE, NEXT_PASSAGE_SEQUENCE))
                    .willReturn(List.of(previous, current, next));
            given(authors.findAllWithAuthorByBookIdIn(List.of(BOOK_ID)))
                    .willReturn(List.of(new AuthorBook(new Author(new AuthorName("테스트 작가")), book)));
        }

        @Nested
        @DisplayName("모델에 제공할 문맥")
        class PromptContext {

            @Test
            @DisplayName("질문 문단과 앞뒤 한 문단을 같은 책에서 조회해 순서대로 전달한다")
            void providesQuestionAndAdjacentPassages() {
                AiReplyPrompt prompt = generateAndCapturePrompt();

                verify(passages).findRangeByBookId(BOOK_ID, PREVIOUS_PASSAGE_SEQUENCE, NEXT_PASSAGE_SEQUENCE);
                assertThat(prompt.paragraphs()).containsExactly("앞 문단", "질문 대상 문장", "뒤 문단");
            }

            @Test
            @DisplayName("도서 정보와 질문 및 페르소나 지침을 전달한다")
            void providesBookQuestionAndPersona() {
                AiReplyPrompt prompt = generateAndCapturePrompt();

                assertThat(prompt)
                        .extracting(AiReplyPrompt::bookTitle, AiReplyPrompt::authors, AiReplyPrompt::targetSentence,
                                AiReplyPrompt::question, AiReplyPrompt::personaInstructions)
                        .containsExactly("문맥을 읽는 책", List.of("테스트 작가"), "질문 대상 문장",
                                "이 문장은 어떤 의미인가요?", "따뜻한 말투로 답한다");
            }

            private AiReplyPrompt generateAndCapturePrompt() {
                given(generators.generateReply(any(), any())).willReturn(GENERATED);

                processor.process(WORK);

                ArgumentCaptor<AiReplyPrompt> prompt = ArgumentCaptor.forClass(AiReplyPrompt.class);
                verify(generators).generateReply(prompt.capture(), any());
                return prompt.getValue();
            }
        }

        @Test
        @DisplayName("작업 도중 예외가 발생하면 답변을 게시하지 않고 실패를 기록한다")
        void recordsFailure() {
            given(generators.generateReply(any(), any())).willThrow(new RuntimeException("작업 실패"));
            given(jobs.fail(sameJob())).willReturn(true);

            processor.process(WORK);

            verify(jobs).fail(sameJob());
            verifyNoInteractions(commentService);
        }

        @Test
        @DisplayName("작업이 실패하면 ERROR 로그에 작업과 오류 유형을 남긴다")
        void logsFailureAsError() {
            given(generators.generateReply(any(), any())).willThrow(new RuntimeException("작업 실패"));
            given(jobs.fail(sameJob())).willReturn(true);

            try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                processor.process(WORK);

                var event = logs.event("aiReply.process", "failure");
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(List.of(logs.field(event, "aiReplyJobId"), logs.field(event, "jobStatus"),
                        logs.field(event, "errorType"))).containsExactly(JOB_ID, "FAILED", "RuntimeException");
            }
        }

        @Test
        @DisplayName("외부 AI 호출이 실패하면 실패 분류·서비스와 외부 응답 상태 코드·거부 원인을 로그에 남긴다")
        void logsGenerationFailureType() {
            given(generators.generateReply(any(), any())).willThrow(new AiGenerationException(
                    AiGenerationFailure.INVALID_REQUEST, "잘못된 요청", 400, null).attributedTo(AiProvider.OPENAI)
                    .rejectedBy(AiRequestRejection.of(400, "unsupported_parameter", "reasoning.effort")));
            given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

            try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                processor.process(WORK);

                var event = logs.event("aiReply.process", "retry");
                assertThat(List.of(logs.field(event, "failureType"), logs.field(event, "provider"),
                        logs.field(event, "providerStatus"), logs.field(event, "rejectionCause"),
                        logs.field(event, "providerErrorCode"), logs.field(event, "providerErrorParam")))
                        .containsExactly("INVALID_REQUEST", "OPENAI", 400, "CONFIGURATION",
                                "unsupported_parameter", "reasoning.effort");
            }
        }

        @Nested
        @DisplayName("생성 실패 재시도")
        class RetryScheduling {

            /**
             * 목적: 일시적인 외부 AI 실패로 질문이 답변을 받지 못하고 끝나는 것을 줄인다.
             * 방법: 재시도할 실패면 작업을 실패로 끝내지 않고 다음 시도 시각을 정해 대기로 되돌리는지 확인한다.
             * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 생성 재시도.
             */
            @Test
            @DisplayName("재시도할 실패면 작업을 실패로 끝내지 않고 다음 시도를 예약한다")
            void schedulesRetryForRetryableFailure() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NO_RESPONSE, "응답 없음"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);
                LocalDateTime before = LocalDateTime.now();

                processor.process(WORK);

                ArgumentCaptor<LocalDateTime> nextAttemptAt = ArgumentCaptor.forClass(LocalDateTime.class);
                verify(jobs).scheduleRetry(sameJob(), nextAttemptAt.capture(), any());
                assertThat(nextAttemptAt.getValue()).isAfter(before);
                verify(jobs, never()).fail(any());
                verifyNoInteractions(commentService);
            }

            @Test
            @DisplayName("모델 출력 실패로 재시도하면 관리자가 원인을 찾도록 출력을 낸 서비스와 실패 사유를 로그에 남긴다")
            void logsUnusableOutputReason() {
                given(generators.generateReply(any(), any())).willThrow(new AiGenerationException(
                        AiGenerationFailure.UNUSABLE_OUTPUT, "AI 응답이 출력 상한에 잘렸습니다.")
                        .attributedTo(AiProvider.ANTHROPIC));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "retry");
                    assertThat(List.of(logs.field(event, "provider"), logs.field(event, "unusableOutputReason")))
                            .containsExactly("ANTHROPIC", "AI 응답이 출력 상한에 잘렸습니다.");
                }
            }

            @Test
            @DisplayName("재시도를 예약하면 WARN 로그에 연속 실패 수와 대기 시간을 남기고, 제공자가 알려 준 대기 시간 대신 기존 간격을 쓴다")
            void logsScheduledRetry() {
                given(generators.generateReply(any(), any())).willThrow(new AiGenerationException(
                        AiGenerationFailure.RATE_LIMITED, "요청 한도 초과", 429, Duration.ofSeconds(2), null));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(workAttempted(LocalDateTime.now(), 1));

                    var event = logs.event("aiReply.process", "retry");
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "failureType"),
                            logs.field(event, "consecutiveFailures")))
                            .containsExactly("PENDING", "RATE_LIMITED", 2);
                    assertThat((Long) logs.field(event, "retryDelayMs")).isBetween(750L, 1_000L);
                }
            }

            @Test
            @DisplayName("재시도하지 않는 실패는 바로 실패로 기록한다")
            void failsImmediatelyForNonRetryableFailure() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.BLOCKED_PROMPT, "막힌 요청"));
                given(jobs.fail(sameJob())).willReturn(true);

                processor.process(WORK);

                verify(jobs).fail(sameJob());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
            }

            @Test
            @DisplayName("첫 시도부터 재시도 기간이 지났으면 실패로 기록한다")
            void failsAfterRetryPeriod() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류"));
                given(jobs.fail(sameJob())).willReturn(true);

                processor.process(workAttempted(LocalDateTime.now().minusHours(4), 20));

                verify(jobs).fail(sameJob());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
            }

            @Test
            @DisplayName("재시도를 예약하기 전에 작업이 취소됐으면 취소로 기록한다")
            void logsCancellationWhenRetryCannotBeScheduled() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NOT_SENT, "연결 실패"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(false);
                given(jobs.statusOf(sameJob())).willReturn(AiReplyJob.Status.CANCELLED);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "success");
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
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NOT_SENT, "연결 실패"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(false);
                given(jobs.statusOf(sameJob())).willReturn(AiReplyJob.Status.PROCESSING);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "success");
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
                given(generators.generateReply(any(), any())).willThrow(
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
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.REFUSED, "모델 거절"));
                given(jobs.reject(sameJob())).willReturn(true);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "rejected");
                    assertThat(event.getLevel()).isEqualTo(Level.INFO);
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "failureType")))
                            .containsExactly("REJECTED", "REFUSED");
                }
            }

            @Test
            @DisplayName("모든 제공자를 쓸 수 없으면 다시 시도하지 않고 관리자 대응을 위해 바로 실패로 기록한다")
            void failsImmediatelyWhenNoProviderIsAvailable() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.NO_PROVIDER, "사용할 수 있는 AI 제공자가 없습니다."));
                given(jobs.fail(sameJob())).willReturn(true);

                processor.process(WORK);

                verify(jobs).fail(sameJob());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
                verify(jobs, never()).reject(any());
            }

            @Test
            @DisplayName("작업의 시도 이력을 생성기에 넘겨 어느 서비스로 생성할지 맡긴다")
            void passesAttemptsToGenerators() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류", 500, null));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                processor.process(WORK);

                verify(generators).generateReply(any(), eq(WORK.attempts()));
            }

            @Test
            @DisplayName("쓸 수 없는 출력이면 모델 출력 실패로 세어 다시 시도한다")
            void countsUnusableOutputWhenRetrying() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "출력 상한에 잘림"));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                processor.process(WORK);

                verify(jobs).scheduleRetry(sameJob(), any(),
                        argThat(failure -> failure.getFailure() == AiGenerationFailure.UNUSABLE_OUTPUT));
                verify(jobs, never()).fail(any());
            }

            @Test
            @DisplayName("모든 서비스가 쓸 수 없는 출력을 냈으면 다시 시도하지 않고 관리자 대응을 위해 실패로 기록한다")
            void failsWhenEveryProviderGaveUnusableOutput() {
                given(generators.generateReply(any(), any())).willThrow(new AiGenerationException(
                        AiGenerationFailure.UNUSABLE_OUTPUT_ON_ALL_PROVIDERS, "모든 제공자 출력 실패"));
                given(jobs.fail(sameJob())).willReturn(true);

                processor.process(WORK);

                verify(jobs).fail(sameJob());
                verify(jobs, never()).scheduleRetry(any(), any(), any());
            }

            @Test
            @DisplayName("한도 소진처럼 제공자 계정 문제면 끊긴 제공자 대신 다음 제공자로 다시 시도한다")
            void retriesAccountFailureOnNextProvider() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.QUOTA_EXCEEDED, "크레딧 소진", 429, null));
                given(jobs.scheduleRetry(sameJob(), any(), any())).willReturn(true);

                processor.process(WORK);

                verify(jobs).scheduleRetry(sameJob(), any(), any());
                verify(jobs, never()).fail(any());
            }

            @Test
            @DisplayName("다른 처리가 이어받은 작업이면 늦게 끝난 처리의 거절을 기록하지 않는다")
            void ignoresRejectionOfSupersededWork() {
                given(generators.generateReply(any(), any())).willThrow(
                        new AiGenerationException(AiGenerationFailure.REFUSED, "모델 거절"));
                given(jobs.reject(sameJob())).willReturn(false);
                given(jobs.statusOf(sameJob())).willReturn(AiReplyJob.Status.PROCESSING);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "skipReason")))
                            .containsExactly("PROCESSING", "superseded");
                }
                verify(jobs, never()).fail(any());
            }
        }

        @Nested
        @DisplayName("생성 결과 게시")
        class Publication {

            @BeforeEach
            void generateAnswer() {
                given(generators.generateReply(any(), any())).willReturn(GENERATED);
            }

            @Test
            @DisplayName("게시 가능한 작업은 생성한 답변과 완료 상태를 기록한다")
            void publishesAnswerAndRecordsSuccess(@Mock Comment reply) {
                givenPublishableJob(reply);

                processor.process(WORK);

                verify(commentService).publishAiReply(question, participant, ANSWER);
                verify(jobs).succeed(sameJob(), eq(REPLY_COMMENT_ID), eq(GENERATED.origin()));
                verify(eventPublisher).publishEvent(new ClubAnalyticsEvent(CLUB_ID, AnalyticsEvent.aiReplyPublished(
                        CLUB_ID, SENTENCE_ID, REPLY_COMMENT_ID, PERSONA_ID, AI_PARTICIPANT_ID, QUESTION_COMMENT_ID)));
            }

            @Test
            @DisplayName("답변 게시 로그는 처리·생성·질문 후 게시까지의 시간을 남기고 원문을 제외한다")
            void logsPublicationTimings(@Mock Comment reply) {
                givenPublishableJob(reply);
                given(question.getCreatedAt()).willReturn(LocalDateTime.now().minusSeconds(3));

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "replyCommentId")))
                            .containsExactly("SUCCEEDED", REPLY_COMMENT_ID);
                    assertThat(List.of(logs.hasField(event, "durationMs"), logs.hasField(event, "generationDurationMs")))
                            .containsOnly(true);
                    assertThat((Long) logs.field(event, "replyLatencyMs")).isGreaterThanOrEqualTo(3_000L);
                    assertThat(logs.structuredText()).doesNotContain(ANSWER.value(), "이 문장은 어떤 의미인가요?");
                }
            }

            private void givenPublishableJob(Comment reply) {
                givenPublishableJob(reply, AiReplyJob.Status.PROCESSING);
            }

            private void givenPublishableJob(Comment reply, AiReplyJob.Status lockedStatus) {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockForPublication(sameJob())).willReturn(lockedStatus);
                given(comments.findByIdForUpdate(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
                given(commentService.publishAiReply(question, participant, ANSWER)).willReturn(reply);
                given(reply.getId()).willReturn(REPLY_COMMENT_ID);
            }

            /**
             * 목적: 외부 AI 호출 중 취소된 작업의 답변이 게시되는 것을 방지한다.
             * 방법: 생성 응답 뒤 작업이 처리 중이 아니면 댓글 저장과 완료 기록이 생기지 않는지 확인한다.
             * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 게시 중 취소.
             */
            @Test
            @DisplayName("작업이 취소됐으면 생성한 답변을 게시하지 않는다")
            void skipsCancelledWork() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.CANCELLED);

                processor.process(WORK);

                verifyNoInteractions(commentService);
                verify(jobs, never()).succeed(any(), anyLong(), any());
            }

            /**
             * 목적: 다른 처리가 정책 거절로 끝낸 작업이라도, 같은 요청에 성공한 답변은 버리지 않는다.
             * 방법: 이어받은 처리가 거절로 끝낸 작업이면, 늦게 끝난 처리가 생성한 답변을 게시하는지 확인한다.
             * 근거: docs/API.md의 AI 답변 기다리기 AI_REPLY_REJECTED.
             */
            @Test
            @DisplayName("같은 작업을 맡았던 다른 처리가 거절로 끝냈어도 생성한 답변을 게시한다")
            void publishesAnswerOfWorkRejectedByAnotherClaim(@Mock Comment reply) {
                givenPublishableJob(reply, AiReplyJob.Status.REJECTED);

                processor.process(WORK);

                verify(commentService).publishAiReply(question, participant, ANSWER);
                verify(jobs).succeed(sameJob(), eq(REPLY_COMMENT_ID), eq(GENERATED.origin()));
            }

            @Test
            @DisplayName("같은 작업을 맡았던 다른 처리가 먼저 게시했으면 생성한 답변을 게시하지 않는다")
            void skipsWorkPublishedByAnotherClaim() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.SUCCEEDED);

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "skipReason")))
                            .containsExactly("SUCCEEDED", "already_published");
                }
                verifyNoInteractions(commentService);
                verify(jobs, never()).succeed(any(), anyLong(), any());
            }

            @Test
            @DisplayName("생성 중 AI가 추방됐으면 답변 대신 취소를 기록한다")
            void cancelsWhenParticipantWasExpelledDuringGeneration() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
                given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.PROCESSING);

                processor.process(WORK);

                verify(jobs).cancel(sameJob());
                verifyNoInteractions(commentService);
            }

            @Test
            @DisplayName("생성 중 질문이 삭제됐으면 답변 대신 취소를 기록한다")
            void cancelsWhenQuestionWasDeletedDuringGeneration() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.PROCESSING);
                given(comments.findByIdForUpdate(QUESTION_COMMENT_ID)).willReturn(Optional.empty());

                try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                    processor.process(WORK);

                    var event = logs.event("aiReply.process", "success");
                    assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "cancelReason")))
                            .containsExactly("CANCELLED", "question_deleted");
                }
                verify(jobs).cancel(sameJob());
                verifyNoInteractions(commentService);
            }
        }

        @Test
        @DisplayName("관리자에게 워커와 같은 프롬프트를 제공자와 무관한 지시문·입력·출력 형식으로 준다")
        void providesProviderNeutralRequestToAdmin() {
            AiReplyJob job = new AiReplyJob(1L, QUESTION_COMMENT_ID, 2L, AI_PARTICIPANT_ID, LocalDateTime.now());

            AiGenerationRequest request = processor.requestOf(job);

            assertThat(request.instructions()).contains("독서 모임의 AI 페르소나로 답하세요");
            assertThat(request.input()).contains("앞 문단", "질문 대상 문장", "뒤 문단");
            assertThat(request.outputFormat()).contains("1000자 이내");
            assertThat(request.isCancelled()).isFalse();
            verifyNoInteractions(generators, jobs);
        }
    }

    @Test
    @DisplayName("질문이 삭제된 작업은 요청 대신 취소 사유를 준다")
    void providesCancelReasonInsteadOfRequest(@Mock AiParticipant participant) {
        AiReplyJob job = new AiReplyJob(1L, QUESTION_COMMENT_ID, 2L, AI_PARTICIPANT_ID, LocalDateTime.now());
        given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
        given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.empty());

        assertThat(processor.requestOf(job)).isEqualTo(new AiGenerationRequest(null, null, null, "question_deleted"));
        verifyNoInteractions(generators);
    }

    @Nested
    @DisplayName("관리자 응답 제출")
    class AdminSubmission {

        private static final String RESPONSE_TEXT = ANSWER.value();

        @Mock
        private Comment question;
        @Mock
        private AiParticipant participant;

        @BeforeEach
        void givenFailedWork() {
            given(jobs.failedWork(JOB_ID)).willReturn(WORK);
        }

        /**
         * 목적: 재시도로 풀 수 없는 실패도 관리자가 다른 AI 서비스로 만든 답변을 게시해 끝낼 수 있게 한다.
         * 방법: 실패한 작업에 제출한 응답 원문을 워커와 같은 경로로 게시하고 완료를 기록하는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 최종 실패 관리자 대응.
         */
        @Test
        @DisplayName("실패한 작업에 제출한 응답을 워커와 같은 경로로 게시하고 완료를 기록한다")
        void publishesSubmittedResponse(@Mock Comment reply, @Mock Club club, @Mock AiPersona persona,
                                        @Mock Sentence sentence) {
            given(participant.getClub()).willReturn(club);
            given(club.getId()).willReturn(CLUB_ID);
            given(participant.getPersona()).willReturn(persona);
            given(persona.getId()).willReturn(PERSONA_ID);
            given(question.getSentence()).willReturn(sentence);
            given(sentence.getId()).willReturn(SENTENCE_ID);
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.FAILED);
            given(comments.findByIdForUpdate(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
            given(commentService.publishAiReply(question, participant, ANSWER)).willReturn(reply);
            given(reply.getId()).willReturn(REPLY_COMMENT_ID);

            try (var logs = new LogCapture(AiReplyJobProcessor.class.getName())) {
                assertThat(processor.submit(JOB_ID, RESPONSE_TEXT))
                        .isEqualTo(new AiGenerationSubmission(REPLY_COMMENT_ID, null));

                var event = logs.event("aiReply.submitResponse", "success");
                assertThat(List.of(logs.field(event, "jobStatus"), logs.field(event, "replyCommentId")))
                        .containsExactly("SUCCEEDED", REPLY_COMMENT_ID);
                assertThat(logs.structuredText()).doesNotContain(ANSWER.value());
            }
            verify(jobs).succeed(sameJob(), eq(REPLY_COMMENT_ID), eq(AiGenerationOrigin.ADMIN));
        }

        /**
         * 목적: 관리자 제출이 워커가 처리 중인 작업과 경합해 답변이 두 번 게시되지 않게 한다.
         * 방법: 게시하려고 잠근 작업이 실패 상태가 아니면 게시하지 않고 거절하는지 확인한다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 생성 최종 실패 관리자 대응.
         */
        @Test
        @DisplayName("잠근 작업이 실패 상태가 아니면 게시하지 않고 거절한다")
        void rejectsWorkNoLongerFailed() {
            var notFailed = new BadRequestException(ErrorCode.AI_JOB_NOT_FAILED, "실패한 작업이 아닙니다.");
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.PROCESSING);
            given(jobs.notFailed(JOB_ID, AiReplyJob.Status.PROCESSING)).willReturn(notFailed);

            assertThatThrownBy(() -> processor.submit(JOB_ID, RESPONSE_TEXT)).isSameAs(notFailed);
            verifyNoInteractions(commentService);
            verify(jobs, never()).succeed(any(), anyLong(), any());
        }

        @Test
        @DisplayName("댓글로 쓸 수 없는 응답은 게시하지 않고 요청 오류로 거절한다")
        void rejectsInvalidResponse() {
            assertThatThrownBy(() -> processor.submit(JOB_ID, " "))
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_RESPONSE_INVALID));
            verifyNoInteractions(participants, commentService);
        }

        @Test
        @DisplayName("AI가 추방됐으면 게시하지 않고 작업을 취소한다")
        void cancelsWhenParticipantWasExpelled() {
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
            given(jobs.lockForPublication(sameJob())).willReturn(AiReplyJob.Status.FAILED);

            assertThat(processor.submit(JOB_ID, RESPONSE_TEXT))
                    .isEqualTo(new AiGenerationSubmission(null, "ai_expelled"));
            verify(jobs).cancel(sameJob());
            verifyNoInteractions(commentService);
        }
    }

    private static AiReplyJobs.Work workAttempted(LocalDateTime firstAttemptedAt, int consecutiveFailures) {
        return new AiReplyJobs.Work(JOB_ID, CLAIM_COUNT, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID,
                new AiGenerationAttempts(firstAttemptedAt, consecutiveFailures, AiUnusableOutputs.NONE));
    }

    private static AiReplyJobs.Work sameJob() {
        return argThat(work -> work.id() == JOB_ID && work.claimCount() == CLAIM_COUNT);
    }

    private Passage passage(Chapter chapter, int sequence, String text) {
        return new Passage(chapter, sequence, List.of(new SentenceContent(text)));
    }
}
