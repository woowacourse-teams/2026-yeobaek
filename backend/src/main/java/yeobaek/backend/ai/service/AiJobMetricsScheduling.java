package yeobaek.backend.ai.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
class AiJobMetricsScheduling {

    // 생성 작업 스케줄러는 작업 선점을 계속 돌리므로, 지표 집계가 그 주기를 늦추지 않도록 따로 둔다.
    @Bean
    ThreadPoolTaskScheduler aiJobMetricsScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-job-metrics-");
        return scheduler;
    }
}
