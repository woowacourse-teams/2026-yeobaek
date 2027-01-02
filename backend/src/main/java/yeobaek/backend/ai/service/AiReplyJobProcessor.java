package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.domain.AiReplyJob.Status;
import yeobaek.backend.ai.domain.AiRetryBackoff;
import yeobaek.backend.ai.domain.AiRetryJitter;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.service.AiCommentGenerators.Generated;
import yeobaek.backend.ai.service.AiReplyJobs.Work;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.ClubAnalyticsEvent;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiReplyJobProcessor {

    private static final String PROCESS_OPERATION = "aiReply.process";
    private static final String SUBMIT_OPERATION = "aiReply.submitResponse";
    private static final String AI_REPLY_JOB_ID = "aiReplyJobId";
    private static final String QUESTION_COMMENT_ID = "questionCommentId";
    private static final String AI_PARTICIPANT_ID = "aiParticipantId";
    private static final String QUESTION_DELETED = "question_deleted";
    private static final String AI_EXPELLED = "ai_expelled";
    private static final String ALREADY_CANCELLED = "already_cancelled";
    private static final String SKIP_REASON = "skipReason";
    private static final String ALREADY_PUBLISHED = "already_published";
    private static final String SUPERSEDED = "superseded";
    private static final String RETRY_RESULT = "retry";
    private static final String REJECTED_RESULT = "rejected";

    private final AiReplyJobs jobs;
    private final AiParticipantRepository participants;
    private final CommentRepository comments;
    private final PassageRepository passages;
    private final AuthorBookRepository authors;
    private final CommentService commentService;
    private final AiCommentGenerators generators;
    private final AiUnusableOutputRecords unusableOutputs;
    private final PlatformTransactionManager transactionManager;
    private final ApplicationEventPublisher eventPublisher;

    public void process(AiReplyJobs.Work work) {
        var progress = new Progress(System.nanoTime());
        log.atInfo().addKeyValue(OPERATION, PROCESS_OPERATION).addKeyValue(AI_REPLY_JOB_ID, work.id())
                .addKeyValue(QUESTION_COMMENT_ID, work.questionCommentId())
                .addKeyValue(AI_PARTICIPANT_ID, work.aiParticipantId())
                .log("AI 답변 작업 처리를 시작합니다.");
        try {
            Preparation preparation = preparePrompt(work.questionCommentId(), work.aiParticipantId());
            if (preparation.cancelReason() != null) {
                jobs.cancel(work);
                logCancelled(work, progress, preparation.cancelReason());
                return;
            }
            progress.questionCreatedAt = preparation.questionCreatedAt();

            long generationStartedAt = System.nanoTime();
            Generated<CommentContent> answer = generators.generateReply(preparation.prompt(), work.attempts());
            progress.generationDurationMs = elapsedMs(generationStartedAt);

            Publication publication = new TransactionTemplate(transactionManager)
                    .execute(status -> publish(work, answer.result(), answer.origin()));
            if (publication == Publication.PUBLISHED_BY_ANOTHER_CLAIM) {
                logPublishedByAnotherClaim(work, progress);
                return;
            }
            if (publication.replyCommentId() == null) {
                logCancelled(work, progress, publication.cancelReason());
                return;
            }
            logSucceeded(work, progress, publication.replyCommentId());
        } catch (RuntimeException exception) {
            // 잡지 않은 예외는 작업을 PROCESSING에 남겨 답변 대기가 끝나지 않으므로 모두 실패나 거절로 기록한다.
            fail(work, progress, exception);
        }
    }

    public AiGenerationRequest requestOf(AiReplyJob job) {
        Preparation preparation = preparePrompt(job.getQuestionCommentId(), job.getAiParticipantId());
        if (preparation.cancelReason() != null) {
            return AiGenerationRequest.cancelled(preparation.cancelReason());
        }
        AiReplyPrompt prompt = preparation.prompt();
        return AiGenerationRequest.of(prompt.instructions(), prompt.inputText(), prompt.outputFormat());
    }

    public AiGenerationSubmission submit(Long jobId, String responseText) {
        Work work = jobs.failedWork(jobId);
        CommentContent answer;
        try {
            answer = AiCommentOutputs.reply(responseText);
        } catch (AiGenerationException exception) {
            throw invalidResponse(work, exception);
        }

        Publication publication = new TransactionTemplate(transactionManager)
                .execute(status -> publishSubmitted(work, answer, AiGenerationOrigin.ADMIN));
        if (publication.replyCommentId() == null) {
            submissionLog(work).addKeyValue("jobStatus", Status.CANCELLED.name())
                    .addKeyValue("cancelReason", publication.cancelReason())
                    .log("관리자가 제출한 AI 답변을 작업이 취소되어 게시하지 않았습니다.");
            return AiGenerationSubmission.cancelled(publication.cancelReason());
        }
        submissionLog(work).addKeyValue("jobStatus", Status.SUCCEEDED.name())
                .addKeyValue("replyCommentId", publication.replyCommentId())
                .log("관리자가 제출한 AI 답변을 게시했습니다.");
        return AiGenerationSubmission.published(publication.replyCommentId());
    }

    private BadRequestException invalidResponse(Work work, AiGenerationException exception) {
        return new BadRequestException(ErrorCode.AI_RESPONSE_INVALID, exception.getMessage(), exception,
                Map.of(AI_REPLY_JOB_ID, String.valueOf(work.id())));
    }

    private LoggingEventBuilder submissionLog(Work work) {
        return log.atInfo().addKeyValue(OPERATION, SUBMIT_OPERATION).addKeyValue(RESULT, SUCCESS)
                .addKeyValue(AI_REPLY_JOB_ID, work.id())
                .addKeyValue(QUESTION_COMMENT_ID, work.questionCommentId())
                .addKeyValue(AI_PARTICIPANT_ID, work.aiParticipantId());
    }

    private Preparation preparePrompt(Long questionCommentId, Long aiParticipantId) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);

        return transaction.execute(status -> {
            Optional<AiParticipant> participant = participants.findParticipantById(aiParticipantId);
            Optional<Comment> question = comments.findById(questionCommentId);
            if (question.isEmpty()) {
                return Preparation.cancelled(QUESTION_DELETED);
            }
            if (participant.isEmpty()) {
                return Preparation.cancelled(AI_EXPELLED);
            }
            Comment comment = question.orElseThrow();
            return new Preparation(buildPrompt(participant.orElseThrow(), comment), comment.getCreatedAt(), null);
        });
    }

    private AiReplyPrompt buildPrompt(AiParticipant participant, Comment question) {
        Sentence sentence = question.getSentence();
        Passage passage = sentence.getPassage();
        Book book = passage.getChapter().getBook();
        int sequence = passage.getSequence().value();

        List<String> authorNames = authors.findAllWithAuthorByBookIdIn(List.of(book.getId())).stream()
                .map(link -> link.getAuthor().getName().value())
                .sorted()
                .toList();
        List<String> paragraphs = passages.findRangeByBookId(book.getId(), sequence - 1, sequence + 1).stream()
                .map(this::passageText)
                .toList();

        return new AiReplyPrompt(
                participant.getPersona().getInstructions(),
                book.getTitle().value(),
                authorNames,
                sentence.getContent(),
                paragraphs,
                question.getContent()
        );
    }

    private Publication publish(AiReplyJobs.Work work, CommentContent content, AiGenerationOrigin origin) {
        // 교착 상태를 피하기 위해 참여자 행 → 작업 행 순서로 잠금
        Optional<AiParticipant> participant = participants.findParticipantByIdForUpdate(work.aiParticipantId());

        // 작업 도중 상태가 바뀌었을 수 있으니 확인 (AI 추방, 질문 삭제 등)
        Status jobStatus = jobs.lockForPublication(work);
        if (jobStatus == Status.SUCCEEDED) {
            return Publication.PUBLISHED_BY_ANOTHER_CLAIM;
        }
        if (jobStatus == Status.CANCELLED) {
            return Publication.cancelled(ALREADY_CANCELLED);
        }
        return publishIfAnswerable(work, participant, content, origin);
    }

    private Publication publishSubmitted(Work work, CommentContent content, AiGenerationOrigin origin) {
        // 교착 상태를 피하기 위해 워커와 같은 참여자 행 → 작업 행 순서로 잠금
        Optional<AiParticipant> participant = participants.findParticipantByIdForUpdate(work.aiParticipantId());
        Status jobStatus = jobs.lockForPublication(work);
        if (jobStatus != Status.FAILED) {
            throw jobs.notFailed(work.id(), jobStatus);
        }
        return publishIfAnswerable(work, participant, content, origin);
    }

    private Publication publishIfAnswerable(Work work, Optional<AiParticipant> participant, CommentContent content,
                                            AiGenerationOrigin origin) {
        if (participant.isEmpty()) {
            jobs.cancel(work);
            return Publication.cancelled(AI_EXPELLED);
        }

        Optional<Comment> question = comments.findByIdForUpdate(work.questionCommentId());
        if (question.isEmpty()) {
            jobs.cancel(work);
            return Publication.cancelled(QUESTION_DELETED);
        }

        AiParticipant activeParticipant = participant.orElseThrow();
        Comment originalQuestion = question.orElseThrow();
        Comment reply = commentService.publishAiReply(originalQuestion, activeParticipant, content);
        jobs.succeed(work, reply.getId(), origin);
        Long clubId = activeParticipant.getClub().getId();
        eventPublisher.publishEvent(new ClubAnalyticsEvent(clubId, AnalyticsEvent.aiReplyPublished(
                clubId, originalQuestion.getSentence().getId(), reply.getId(), activeParticipant.getPersona().getId(),
                work.aiParticipantId(), work.questionCommentId())));
        return new Publication(reply.getId(), null);
    }

    private void logPublishedByAnotherClaim(Work work, Progress progress) {
        completionLog(log.atInfo(), work, progress, SUCCESS, Status.SUCCEEDED)
                .addKeyValue(SKIP_REASON, ALREADY_PUBLISHED)
                .log("같은 작업을 맡았던 다른 처리가 먼저 게시해 생성한 답변을 게시하지 않았습니다.");
    }

    private void logCancelled(Work work, Progress progress, String reason) {
        completionLog(log.atInfo(), work, progress, SUCCESS, Status.CANCELLED)
                .addKeyValue("cancelReason", reason)
                .log("AI 답변 작업이 취소되어 답변을 게시하지 않았습니다.");
    }

    private void logSucceeded(Work work, Progress progress, Long replyCommentId) {
        LoggingEventBuilder event = completionLog(log.atInfo(), work, progress, SUCCESS, Status.SUCCEEDED)
                .addKeyValue("replyCommentId", replyCommentId);
        if (progress.questionCreatedAt != null) {
            event = event.addKeyValue("replyLatencyMs",
                    Duration.between(progress.questionCreatedAt, LocalDateTime.now()).toMillis());
        }
        event.log("AI 답변을 게시했습니다.");
    }

    private void fail(Work work, Progress progress, RuntimeException exception) {
        unusableOutputs.recordReply(work.id(), exception);
        LocalDateTime failedAt = LocalDateTime.now();
        Optional<LocalDateTime> nextAttemptAt = nextAttemptAt(work, exception, failedAt);
        if (nextAttemptAt.isPresent()) {
            retry(work, progress, exception, failedAt, nextAttemptAt.orElseThrow());
            return;
        }
        if (isRefused(exception)) {
            reject(work, progress, exception);
            return;
        }
        if (!jobs.fail(work)) {
            logIgnoredFailure(work, progress, exception);
            return;
        }
        failureDetails(completionLog(log.atError(), work, progress, "failure", Status.FAILED), exception)
                .log("AI 답변 생성 작업에 실패했습니다.");
    }

    // 정책 거절은 사용자의 요청이 부적절해 생긴 결과라 관리자 대응이 필요한 실패와 구분한다.
    private boolean isRefused(RuntimeException exception) {
        return exception instanceof AiGenerationException generation
                && generation.getFailure() == AiGenerationFailure.REFUSED;
    }

    private void reject(Work work, Progress progress, RuntimeException exception) {
        if (!jobs.reject(work)) {
            logIgnoredFailure(work, progress, exception);
            return;
        }
        failureDetails(completionLog(log.atInfo(), work, progress, REJECTED_RESULT, Status.REJECTED), exception)
                .log("외부 AI가 정책 위반으로 거절해 AI 답변을 생성하지 않습니다.");
    }

    private Optional<LocalDateTime> nextAttemptAt(Work work, RuntimeException exception, LocalDateTime failedAt) {
        if (!(exception instanceof AiGenerationException generation) || !generation.getFailure().isRetryable()) {
            return Optional.empty();
        }
        return work.attempts().nextAttemptAfterFailure(
                AiRetryBackoff.REPLY, failedAt, AiRetryJitter.random());
    }

    private void retry(Work work, Progress progress, RuntimeException exception, LocalDateTime failedAt,
                       LocalDateTime nextAttemptAt) {
        AiGenerationException failure = exception instanceof AiGenerationException generation ? generation : null;
        if (!jobs.scheduleRetry(work, nextAttemptAt, failure)) {
            logIgnoredFailure(work, progress, exception);
            return;
        }
        failureDetails(completionLog(log.atWarn(), work, progress, RETRY_RESULT, Status.PENDING), exception)
                .addKeyValue("consecutiveFailures", work.attempts().consecutiveFailures() + 1)
                .addKeyValue("retryDelayMs", Duration.between(failedAt, nextAttemptAt).toMillis())
                .log("AI 답변 생성에 실패해 다시 시도합니다.");
    }

    private void logIgnoredFailure(Work work, Progress progress, RuntimeException exception) {
        Status jobStatus = jobs.statusOf(work);
        if (jobStatus == Status.CANCELLED) {
            logFailureOfCancelledJob(work, progress, exception);
            return;
        }
        completionLog(log.atInfo(), work, progress, SUCCESS, jobStatus)
                .addKeyValue(SKIP_REASON, jobStatus == Status.SUCCEEDED ? ALREADY_PUBLISHED : SUPERSEDED)
                .addKeyValue("errorType", exception.getClass().getSimpleName())
                .log("다른 처리가 이어받은 답변 작업이라 이 처리의 생성 실패는 기록하지 않습니다.");
    }

    private void logFailureOfCancelledJob(Work work, Progress progress, RuntimeException exception) {
        completionLog(log.atInfo(), work, progress, SUCCESS, Status.CANCELLED)
                .addKeyValue("cancelReason", ALREADY_CANCELLED)
                .addKeyValue("errorType", exception.getClass().getSimpleName())
                .log("취소된 AI 답변 작업의 생성 실패는 기록하지 않습니다.");
    }

    private LoggingEventBuilder failureDetails(LoggingEventBuilder event, RuntimeException exception) {
        LoggingEventBuilder detailed = event.addKeyValue("errorType", exception.getClass().getSimpleName());
        if (exception instanceof AiGenerationException generation) {
            detailed = detailed.addKeyValue("failureType", generation.getFailure().name());
            // 모델 출력 실패의 사유는 고정 문구와 종료 사유로만 만들어 원문이 섞이지 않는다.
            if (generation.getFailure() == AiGenerationFailure.UNUSABLE_OUTPUT) {
                detailed = detailed.addKeyValue("unusableOutputReason", generation.getMessage());
            }
            if (generation.getProvider() != null) {
                detailed = detailed.addKeyValue("provider", generation.getProvider().name());
            }
            if (generation.getProviderStatus() != null) {
                detailed = detailed.addKeyValue("providerStatus", generation.getProviderStatus());
            }
            if (generation.getRejection() != null) {
                detailed = generation.getRejection().addTo(detailed);
            }
        }
        return detailed;
    }

    private LoggingEventBuilder completionLog(LoggingEventBuilder level, Work work, Progress progress,
                                              String result, Status jobStatus) {
        LoggingEventBuilder event = level.addKeyValue(OPERATION, PROCESS_OPERATION).addKeyValue(RESULT, result)
                .addKeyValue(AI_REPLY_JOB_ID, work.id())
                .addKeyValue(QUESTION_COMMENT_ID, work.questionCommentId())
                .addKeyValue(AI_PARTICIPANT_ID, work.aiParticipantId())
                .addKeyValue("jobStatus", jobStatus.name())
                .addKeyValue("durationMs", elapsedMs(progress.startedAt));
        if (progress.generationDurationMs != null) {
            event = event.addKeyValue("generationDurationMs", progress.generationDurationMs);
        }
        return event;
    }

    private long elapsedMs(long startedAt) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
    }

    private String passageText(Passage passage) {
        return passage.getSentences().stream()
                .map(Sentence::getContent)
                .collect(Collectors.joining());
    }

    private static final class Progress {

        private final long startedAt;
        private LocalDateTime questionCreatedAt;
        private Long generationDurationMs;

        private Progress(long startedAt) {
            this.startedAt = startedAt;
        }
    }

    private record Preparation(AiReplyPrompt prompt, LocalDateTime questionCreatedAt, String cancelReason) {

        private static Preparation cancelled(String reason) {
            return new Preparation(null, null, reason);
        }
    }

    private record Publication(Long replyCommentId, String cancelReason) {

        private static final Publication PUBLISHED_BY_ANOTHER_CLAIM = new Publication(null, null);

        private static Publication cancelled(String reason) {
            return new Publication(null, reason);
        }
    }
}
