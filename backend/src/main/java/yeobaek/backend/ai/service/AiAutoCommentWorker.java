package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;

import java.util.function.Consumer;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "yeobaek.ai.worker-enabled", havingValue = "true", matchIfMissing = true)
@Slf4j
class AiAutoCommentWorker {

    private static final String CREATE_JOBS_OPERATION = "aiAutoComment.createJobs";
    private static final String FAILURE_MESSAGE = "AI 자동 댓글 작업 생성에 실패했습니다.";

    private final AiAutoCommentJobCreator jobCreator;
    private final AiAutoCommentJobs jobs;
    private final AiAutoCommentJobProcessor processor;
    private final AiGenerationDispatcher dispatcher;

    AiAutoCommentWorker(AiAutoCommentJobCreator jobCreator, AiAutoCommentJobs jobs,
                        AiAutoCommentJobProcessor processor,
                        @Qualifier("aiAutoCommentDispatcher") AiGenerationDispatcher dispatcher) {
        this.jobCreator = jobCreator;
        this.jobs = jobs;
        this.processor = processor;
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiAutoCommentScheduler")
    public void createJobsForInvitation() {
        createJobs("invitation", jobCreator::createJobsForPendingInvitation, jobCreator::markInvitationFailed);
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiAutoCommentScheduler")
    public void createJobsForProgressChange() {
        createJobs("progressChange", jobCreator::createJobsForPendingProgressChange, jobCreator::markProgressChangeFailed);
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiAutoCommentScheduler")
    public void generateAutoComment() {
        dispatcher.dispatch(jobs::claimPendingJob, processor::process);
    }

    private void createJobs(String eventType, Runnable jobCreation, Consumer<Long> markFailed) {
        try {
            jobCreation.run();
        } catch (AutoCommentJobCreationException exception) {
            recordFailure(eventType, exception, markFailed);
        } catch (RuntimeException exception) {
            failureLog(eventType, null, exception).addKeyValue("failureRecorded", false).log(FAILURE_MESSAGE);
        }
    }

    private void recordFailure(String eventType, AutoCommentJobCreationException exception, Consumer<Long> markFailed) {
        LoggingEventBuilder failureLog = failureLog(eventType, exception.getEventId(), exception.getCause());
        try {
            markFailed.accept(exception.getEventId());
            failureLog = failureLog.addKeyValue("failureRecorded", true);
        } catch (RuntimeException recordException) {
            failureLog = failureLog.addKeyValue("failureRecorded", false)
                    .addKeyValue("recordErrorType", recordException.getClass().getSimpleName());
        }
        failureLog.log(FAILURE_MESSAGE);
    }

    private LoggingEventBuilder failureLog(String eventType, Long eventId, Throwable exception) {
        return log.atError().addKeyValue(OPERATION, CREATE_JOBS_OPERATION).addKeyValue(RESULT, "failure")
                .addKeyValue("eventType", eventType).addKeyValue("eventId", eventId)
                .addKeyValue("errorType", exception.getClass().getSimpleName());
    }
}
