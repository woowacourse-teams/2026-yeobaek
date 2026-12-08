package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.annotation.ScheduledAnnotationBeanPostProcessor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class AiReplySchedulingTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(AiReplyScheduling.class);

    @Test
    @DisplayName("Spring의 예약 작업 실행을 활성화한다")
    void enablesScheduling() {
        contextRunner.run(context -> assertThat(context).hasSingleBean(ScheduledAnnotationBeanPostProcessor.class));
    }

    @Test
    @DisplayName("AI 답변용 스케줄러를 aiReplyScheduler라는 이름으로 등록한다")
    void registersAiReplyScheduler() {
        contextRunner.run(context -> {
            ThreadPoolTaskScheduler scheduler = context.getBean("aiReplyScheduler", ThreadPoolTaskScheduler.class);

            assertThat(scheduler.getThreadNamePrefix()).isEqualTo("ai-reply-");
        });
    }
}
