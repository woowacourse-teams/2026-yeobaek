package yeobaek.backend.ai.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class AiAutoCommentScheduling {

    private static final int INVITATION_JOB_CREATION_THREADS = 1;
    private static final int PROGRESS_JOB_CREATION_THREADS = 1;
    private static final int GENERATION_POLLING_THREADS = 1;

    @Bean
    ThreadPoolTaskScheduler aiAutoCommentScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-auto-comment-");
        scheduler.setPoolSize(INVITATION_JOB_CREATION_THREADS + PROGRESS_JOB_CREATION_THREADS
                + GENERATION_POLLING_THREADS);
        return scheduler;
    }

    @Bean(defaultCandidate = false)
    @Qualifier("aiAutoCommentDispatcher")
    AiGenerationDispatcher<AiAutoCommentJobs.Work> aiAutoCommentDispatcher(
            AiAutoCommentJobs jobs, AiAutoCommentJobProcessor processor,
            @Value("${yeobaek.ai.auto-comment.concurrency:4}") int concurrency) {
        return AiGenerationDispatcher.create("ai-auto-comment-generation-", concurrency, jobs::claimPendingJob,
                processor::process);
    }
}
