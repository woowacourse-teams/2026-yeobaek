package yeobaek.backend.ai.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class AiProviderProbeScheduling {

    // 시험 요청은 최대 30초 걸리므로, 생성 작업 선점 주기를 막지 않도록 따로 둔다.
    @Bean
    ThreadPoolTaskScheduler aiProviderProbeScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-provider-probe-");
        return scheduler;
    }
}
