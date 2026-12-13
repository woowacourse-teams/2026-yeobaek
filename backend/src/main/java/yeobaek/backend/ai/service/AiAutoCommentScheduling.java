package yeobaek.backend.ai.service;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 자동 댓글은 답변과 다른 스케줄러에서 처리해, 몰려 들어온 자동 댓글 작업이 답변 처리를 막지 않게 한다.
 * 계획(DB 작업)과 생성(외부 호출)이 서로 기다리지 않도록 스레드를 두 개 둔다.
 */
@Configuration
class AiAutoCommentScheduling {

    private static final int POOL_SIZE = 2;

    @Bean
    ThreadPoolTaskScheduler aiAutoCommentScheduler() {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setThreadNamePrefix("ai-auto-comment-");
        scheduler.setPoolSize(POOL_SIZE);
        return scheduler;
    }
}
