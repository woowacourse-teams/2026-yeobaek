package yeobaek.backend.ai.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "yeobaek.ai.worker-enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
class AiReplyWorker {

    private final AiReplyJobs jobs;
    private final AiReplyJobProcessor processor;

    @Scheduled(fixedDelay = 500, scheduler = "aiReplyScheduler")
    public void processNext() {
        jobs.claimPendingJob().ifPresent(processor::process);
    }
}
