package yeobaek.backend.ai.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
class AiReplyScheduling {

    @Bean
    ThreadPoolTaskScheduler aiReplyScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-reply-");
        return scheduler;
    }

    @Bean(defaultCandidate = false)
    @Qualifier("aiReplyDispatcher")
    AiGenerationDispatcher<AiReplyJobs.Work> aiReplyDispatcher(
            AiReplyJobs jobs, AiReplyJobProcessor processor,
            @Value("${yeobaek.ai.reply.concurrency:6}") int concurrency) {
        return AiGenerationDispatcher.create("ai-reply-generation-", concurrency, jobs::claimPendingJob,
                processor::process);
    }
}
