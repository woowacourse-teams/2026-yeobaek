package yeobaek.backend.ai.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class AiUnusableOutputScheduling {

    @Bean
    ThreadPoolTaskScheduler aiUnusableOutputScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-unusable-output-");
        return scheduler;
    }
}
