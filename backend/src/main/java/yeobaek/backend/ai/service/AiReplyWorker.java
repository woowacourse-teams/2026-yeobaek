package yeobaek.backend.ai.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "yeobaek.ai.worker-enabled", havingValue = "true", matchIfMissing = true)
class AiReplyWorker {

    private final AiGenerationDispatcher<AiReplyJobs.Work> dispatcher;

    AiReplyWorker(@Qualifier("aiReplyDispatcher") AiGenerationDispatcher<AiReplyJobs.Work> dispatcher) {
        this.dispatcher = dispatcher;
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiReplyScheduler")
    public void processNext() {
        dispatcher.dispatch();
    }
}
