package yeobaek.backend.ai.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "yeobaek.ai.worker-enabled", havingValue = "true", matchIfMissing = true)
class AiReplyWorker {

    private final AiReplyJobs jobs;
    private final AiReplyJobProcessor processor;
    private final AiGenerationDispatcher dispatcher;

    AiReplyWorker(AiReplyJobs jobs, AiReplyJobProcessor processor,
                  @Qualifier("aiReplyDispatcher") AiGenerationDispatcher dispatcher) {
        this.jobs = jobs;
        this.processor = processor;
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiReplyScheduler")
    public void processNext() {
        dispatcher.dispatch(jobs::claimPendingJob, processor::process);
    }
}
