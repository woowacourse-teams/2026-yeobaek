package yeobaek.backend.ai.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class AiAutoCommentScheduling {

    private static final int INVITATION_JOB_CREATION_THREADS = 1;
    private static final int PROGRESS_JOB_CREATION_THREADS = 1;
    private static final int GENERATION_THREADS = 1;

    @Bean
    ThreadPoolTaskScheduler aiAutoCommentScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-auto-comment-");
        scheduler.setPoolSize(INVITATION_JOB_CREATION_THREADS + PROGRESS_JOB_CREATION_THREADS + GENERATION_THREADS);
        return scheduler;
    }
}
