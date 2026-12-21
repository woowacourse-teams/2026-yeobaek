package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Arrays;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

class AiAutoCommentSchedulingTest {

    /**
     * 목적: 몰려 들어온 자동 댓글 작업이 질문 답변 처리를 늦추지 않게 한다.
     * 방법: 자동 댓글 워커의 모든 작업이 답변 스케줄러가 아닌 전용 스케줄러에서 실행되는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 처리 분리.
     */
    @Test
    @DisplayName("자동 댓글 워커는 답변 스케줄러와 다른 전용 스케줄러에서 실행된다")
    void runsOnDedicatedScheduler() {
        assertThat(Arrays.stream(AiAutoCommentWorker.class.getDeclaredMethods())
                .map(method -> method.getAnnotation(Scheduled.class))
                .filter(Objects::nonNull)
                .map(Scheduled::scheduler))
                .hasSize(3)
                .containsOnly("aiAutoCommentScheduler");
    }

    /**
     * 목적: 외부 AI 응답을 기다리는 동안에도 진도 변경과 AI 초대로 계속 작업을 생성하게 한다.
     * 방법: 전용 스케줄러에서 한 작업이 멈춰 있는 동안 다른 작업이 실행되는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 처리 분리.
     */
    @Test
    @DisplayName("댓글 생성이 외부 응답을 기다리는 동안에도 작업 생성이 실행된다")
    void jobCreationRunsWhileGenerationWaits() throws InterruptedException {
        ThreadPoolTaskScheduler scheduler = new AiAutoCommentScheduling().aiAutoCommentScheduler();
        scheduler.initialize();
        var generationStarted = new CountDownLatch(1);
        var releaseGeneration = new CountDownLatch(1);
        var jobCreationRan = new CountDownLatch(1);
        try {
            scheduler.scheduleWithFixedDelay(() -> {
                generationStarted.countDown();
                awaitQuietly(releaseGeneration);
            }, Duration.ofMillis(10));
            assertThat(generationStarted.await(5, TimeUnit.SECONDS)).isTrue();

            scheduler.scheduleWithFixedDelay(jobCreationRan::countDown, Duration.ofMillis(10));

            assertThat(jobCreationRan.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            releaseGeneration.countDown();
            scheduler.shutdown();
        }
    }

    private void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}
