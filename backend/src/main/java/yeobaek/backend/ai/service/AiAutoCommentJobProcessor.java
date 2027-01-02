package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiAutoCommentJob.Status;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiRetryBackoff;
import yeobaek.backend.ai.domain.AiRetryJitter;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.service.AiAutoCommentJobs.Work;
import yeobaek.backend.ai.service.AiCommentGenerators.Generated;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.book.repository.SentenceRepository;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.ClubAnalyticsEvent;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiAutoCommentJobProcessor {

    private static final String PROCESS_OPERATION = "aiAutoComment.process";
    private static final String SUBMIT_OPERATION = "aiAutoComment.submitResponse";
    private static final String AI_AUTO_COMMENT_JOB_ID = "aiAutoCommentJobId";
    private static final String AI_PARTICIPANT_ID = "aiParticipantId";
    private static final String AI_EXPELLED = "ai_expelled";
    private static final String ALREADY_CANCELLED = "already_cancelled";
    private static final String SKIP_REASON = "skipReason";
    private static final String ALREADY_PUBLISHED = "already_published";
    private static final String SUPERSEDED = "superseded";
    private static final String RETRY_RESULT = "retry";
    private static final String REJECTED_RESULT = "rejected";

    private final AiAutoCommentJobs jobs;
    private final AiParticipantRepository participants;
    private final PassageRepository passages;
    private final SentenceRepository sentences;
    private final AuthorBookRepository authors;
    private final CommentService commentService;
    private final AiCommentGenerators generators;
    private final AiUnusableOutputRecords unusableOutputs;
    private final PlatformTransactionManager transactionManager;
    private final ApplicationEventPublisher eventPublisher;

    public void process(Work work) {
        var progress = new Progress(System.nanoTime());
        log.atInfo().addKeyValue(OPERATION, PROCESS_OPERATION).addKeyValue(AI_AUTO_COMMENT_JOB_ID, work.id())
                .addKeyValue(AI_PARTICIPANT_ID, work.aiParticipantId())
                .log("AI 자동 댓글 작업 처리를 시작합니다.");
        try {
            Optional<PreparedComment> prepared = prepare(work);
            if (prepared.isEmpty()) {
                jobs.cancel(work);
                logCancelled(work, progress, AI_EXPELLED);
                return;
            }

            long generationStartedAt = System.nanoTime();
            PreparedComment comment = prepared.orElseThrow();
            Generated<ValidComment> generated = generators.generateAutoComment(comment.prompt(), work.attempts(),
                    draft -> validComment(comment, draft));
            progress.generationDurationMs = elapsedMs(generationStartedAt);

            Publication publication = new TransactionTemplate(transactionManager)
                    .execute(status -> publish(work, generated.result().sentenceId(), generated.result().content(),
                            generated.origin()));
            if (publication == Publication.PUBLISHED_BY_ANOTHER_CLAIM) {
                logPublishedByAnotherClaim(work, progress);
                return;
            }
            if (publication.commentId() == null) {
                logCancelled(work, progress, publication.cancelReason());
                return;
            }
            completionLog(log.atInfo(), work, progress, SUCCESS, Status.SUCCEEDED)
                    .addKeyValue("commentId", publication.commentId())
                    .log("AI 자동 댓글을 게시했습니다.");
        } catch (RuntimeException exception) {
            // 잡지 않은 예외는 작업을 PROCESSING에 남기므로 모두 실패나 거절로 기록한다.
            fail(work, progress, exception);
        }
    }

    public AiGenerationRequest requestOf(AiAutoCommentJob job) {
        return prepare(job.getAiParticipantId(), job.range())
                .map(PreparedComment::prompt)
                .map(prompt -> AiGenerationRequest.of(prompt.instructions(), prompt.inputText(), prompt.outputFormat()))
                .orElseGet(() -> AiGenerationRequest.cancelled(AI_EXPELLED));
    }

    public AiGenerationSubmission submit(Long jobId, String responseText) {
        Work work = jobs.failedWork(jobId);
        Optional<PreparedComment> prepared = prepare(work);
        if (prepared.isEmpty()) {
            jobs.cancel(work);
            return cancelledSubmission(work, AI_EXPELLED);
        }

        Long sentenceId;
        CommentContent content;
        try {
            AiAutoCommentDraft draft = AiCommentOutputs.draft(responseText);
            sentenceId = prepared.orElseThrow().sentenceIdOf(draft.sentenceNumber());
            content = validContent(draft.content());
        } catch (AiGenerationException exception) {
            throw new BadRequestException(ErrorCode.AI_RESPONSE_INVALID, exception.getMessage(), exception,
                    Map.of(AI_AUTO_COMMENT_JOB_ID, String.valueOf(work.id())));
        }

        Publication publication = new TransactionTemplate(transactionManager)
                .execute(status -> publishSubmitted(work, sentenceId, content, AiGenerationOrigin.ADMIN));
        if (publication.commentId() == null) {
            return cancelledSubmission(work, publication.cancelReason());
        }
        submissionLog(work).addKeyValue("jobStatus", Status.SUCCEEDED.name())
                .addKeyValue("commentId", publication.commentId())
                .log("관리자가 제출한 AI 자동 댓글을 게시했습니다.");
        return AiGenerationSubmission.published(publication.commentId());
    }

    private AiGenerationSubmission cancelledSubmission(Work work, String reason) {
        submissionLog(work).addKeyValue("jobStatus", Status.CANCELLED.name())
                .addKeyValue("cancelReason", reason)
                .log("관리자가 제출한 AI 자동 댓글을 작업이 취소되어 게시하지 않았습니다.");
        return AiGenerationSubmission.cancelled(reason);
    }

    private LoggingEventBuilder submissionLog(Work work) {
        return log.atInfo().addKeyValue(OPERATION, SUBMIT_OPERATION).addKeyValue(RESULT, SUCCESS)
                .addKeyValue(AI_AUTO_COMMENT_JOB_ID, work.id())
                .addKeyValue(AI_PARTICIPANT_ID, work.aiParticipantId());
    }

    private Optional<PreparedComment> prepare(Work work) {
        return prepare(work.aiParticipantId(), work.range());
    }

    private Optional<PreparedComment> prepare(Long aiParticipantId, PassageRange range) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);

        return transaction.execute(status -> participants.findParticipantById(aiParticipantId)
                .map(participant -> buildPrompt(participant, range)));
    }

    private PreparedComment buildPrompt(AiParticipant participant, PassageRange range) {
        Book book = participant.getClub().getBook();
        int from = Math.max(range.from() - 1, 1);

        String previousParagraph = null;
        List<List<String>> paragraphs = new ArrayList<>();
        List<Long> sentenceIds = new ArrayList<>();
        for (Passage passage : passages.findRangeByBookId(book.getId(), from, range.to())) {
            if (passage.getSequence().value() < range.from()) {
                previousParagraph = passageText(passage);
                continue;
            }
            paragraphs.add(passage.getSentences().stream().map(Sentence::getContent).toList());
            passage.getSentences().forEach(sentence -> sentenceIds.add(sentence.getId()));
        }

        List<String> authorNames = authors.findAllWithAuthorByBookIdIn(List.of(book.getId())).stream()
                .map(link -> link.getAuthor().getName().value())
                .sorted()
                .toList();
        var prompt = new AiAutoCommentPrompt(participant.getPersona().getInstructions(), book.getTitle().value(),
                authorNames, previousParagraph, paragraphs);
        return new PreparedComment(prompt, sentenceIds);
    }

    private ValidComment validComment(PreparedComment comment, AiAutoCommentDraft draft) {
        try {
            return new ValidComment(comment.sentenceIdOf(draft.sentenceNumber()), validContent(draft.content()));
        } catch (AiGenerationException exception) {
            exception.withOutput(AiCommentOutputs.text(draft));
            throw exception;
        }
    }

    private CommentContent validContent(String content) {
        if (content.isBlank() || content.length() > AiAutoCommentPrompt.MAX_CONTENT_LENGTH) {
            throw new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT,
                    "AI 자동 댓글이 비었거나 허용 길이를 넘었습니다.");
        }
        return new CommentContent(content);
    }

    private Publication publish(Work work, Long sentenceId, CommentContent content, AiGenerationOrigin origin) {
        // 교착 상태를 피하기 위해 참여자 행 → 작업 행 순서로 잠금
        Optional<AiParticipant> participant = participants.findParticipantByIdForUpdate(work.aiParticipantId());

        Status jobStatus = jobs.lockForPublication(work);
        if (jobStatus == Status.SUCCEEDED) {
            return Publication.PUBLISHED_BY_ANOTHER_CLAIM;
        }
        if (jobStatus == Status.CANCELLED) {
            return Publication.cancelled(ALREADY_CANCELLED);
        }
        return publishIfParticipating(work, participant, sentenceId, content, origin);
    }

    private Publication publishSubmitted(Work work, Long sentenceId, CommentContent content,
                                         AiGenerationOrigin origin) {
        // 교착 상태를 피하기 위해 워커와 같은 참여자 행 → 작업 행 순서로 잠금
        Optional<AiParticipant> participant = participants.findParticipantByIdForUpdate(work.aiParticipantId());
        Status jobStatus = jobs.lockForPublication(work);
        if (jobStatus != Status.FAILED) {
            throw jobs.notFailed(work.id(), jobStatus);
        }
        return publishIfParticipating(work, participant, sentenceId, content, origin);
    }

    private Publication publishIfParticipating(Work work, Optional<AiParticipant> participant, Long sentenceId,
                                               CommentContent content, AiGenerationOrigin origin) {
        if (participant.isEmpty()) {
            jobs.cancel(work);
            return Publication.cancelled(AI_EXPELLED);
        }

        Sentence sentence = sentences.findById(sentenceId)
                .orElseThrow(() -> new IllegalStateException("자동 댓글을 달 문장이 존재하지 않습니다."));
        AiParticipant activeParticipant = participant.orElseThrow();
        Comment comment = commentService.publishAiAutoComment(sentence, activeParticipant, content);
        jobs.succeed(work, comment.getId(), origin);
        Long clubId = activeParticipant.getClub().getId();
        eventPublisher.publishEvent(new ClubAnalyticsEvent(clubId, AnalyticsEvent.aiAutoCommentPublished(
                clubId, sentenceId, comment.getId(), activeParticipant.getPersona().getId(),
                work.aiParticipantId(), work.id())));
        return new Publication(comment.getId(), null);
    }

    private void logPublishedByAnotherClaim(Work work, Progress progress) {
        completionLog(log.atInfo(), work, progress, SUCCESS, Status.SUCCEEDED)
                .addKeyValue(SKIP_REASON, ALREADY_PUBLISHED)
                .log("같은 작업을 맡았던 다른 처리가 먼저 게시해 생성한 자동 댓글을 게시하지 않았습니다.");
    }

    private void logCancelled(Work work, Progress progress, String reason) {
        completionLog(log.atInfo(), work, progress, SUCCESS, Status.CANCELLED)
                .addKeyValue("cancelReason", reason)
                .log("AI 자동 댓글 작업이 취소되어 댓글을 게시하지 않았습니다.");
    }

    private void fail(Work work, Progress progress, RuntimeException exception) {
        unusableOutputs.recordAutoComment(work.id(), exception);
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
                .log("AI 자동 댓글 생성 작업에 실패했습니다.");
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
                .log("외부 AI가 정책 위반으로 거절해 AI 자동 댓글을 생성하지 않습니다.");
    }

    private Optional<LocalDateTime> nextAttemptAt(Work work, RuntimeException exception, LocalDateTime failedAt) {
        if (!(exception instanceof AiGenerationException generation) || !generation.getFailure().isRetryable()) {
            return Optional.empty();
        }
        return work.attempts().nextAttemptAfterFailure(AiRetryBackoff.AUTO_COMMENT, failedAt,
                AiRetryJitter.random());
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
                .log("AI 자동 댓글 생성에 실패해 다시 시도합니다.");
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
                .log("다른 처리가 이어받은 자동 댓글 작업이라 이 처리의 생성 실패는 기록하지 않습니다.");
    }

    private void logFailureOfCancelledJob(Work work, Progress progress, RuntimeException exception) {
        completionLog(log.atInfo(), work, progress, SUCCESS, Status.CANCELLED)
                .addKeyValue("cancelReason", ALREADY_CANCELLED)
                .addKeyValue("errorType", exception.getClass().getSimpleName())
                .log("취소된 AI 자동 댓글 작업의 생성 실패는 기록하지 않습니다.");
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
                .addKeyValue(AI_AUTO_COMMENT_JOB_ID, work.id())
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
        private Long generationDurationMs;

        private Progress(long startedAt) {
            this.startedAt = startedAt;
        }
    }

    private record PreparedComment(AiAutoCommentPrompt prompt, List<Long> sentenceIds) {

        PreparedComment {
            sentenceIds = List.copyOf(sentenceIds);
        }

        Long sentenceIdOf(int sentenceNumber) {
            if (sentenceNumber < 1 || sentenceNumber > sentenceIds.size()) {
                throw new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT,
                        "AI가 고른 문장 번호가 범위 밖입니다: " + sentenceNumber);
            }
            return sentenceIds.get(sentenceNumber - 1);
        }
    }

    private record ValidComment(Long sentenceId, CommentContent content) {
    }

    private record Publication(Long commentId, String cancelReason) {

        private static final Publication PUBLISHED_BY_ANOTHER_CLAIM = new Publication(null, null);

        private static Publication cancelled(String reason) {
            return new Publication(null, reason);
        }
    }
}
