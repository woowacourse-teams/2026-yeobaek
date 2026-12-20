package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 최종 실패는 로그가 유실되면 알 수 없으므로, 관리자가 대응할 때까지 남는 DB 상태를 주기적으로 세어 알린다.
@Component
@Slf4j
class AiJobFailureMetrics {

    static final String FAILED_JOBS = "yeobaek.ai.jobs.failed";
    private static final String COUNT_OPERATION = "aiJob.countFailed";

    private final AiReplyJobs replyJobs;
    private final AiAutoCommentJobs autoCommentJobs;
    // 지표를 읽을 때마다 COUNT 쿼리를 보내지 않도록 마지막으로 센 값을 노출한다.
    private final AtomicLong failedReplies = new AtomicLong();
    private final AtomicLong failedAutoComments = new AtomicLong();

    AiJobFailureMetrics(AiReplyJobs replyJobs, AiAutoCommentJobs autoCommentJobs, MeterRegistry registry) {
        this.replyJobs = replyJobs;
        this.autoCommentJobs = autoCommentJobs;
        register(registry, "reply", failedReplies);
        register(registry, "auto_comment", failedAutoComments);
    }

    private void register(MeterRegistry registry, String type, AtomicLong count) {
        Gauge.builder(FAILED_JOBS, count, AtomicLong::get)
                .description("관리자 대응을 기다리는 실패한 AI 생성 작업 수")
                .tag("type", type)
                .register(registry);
    }

    @Scheduled(initialDelay = 0, fixedRate = 60_000, scheduler = "aiJobMetricsScheduler")
    void refresh() {
        try {
            failedReplies.set(replyJobs.countFailed());
            failedAutoComments.set(autoCommentJobs.countFailed());
        } catch (RuntimeException exception) {
            // 다음 주기에 다시 세면 회복되므로, 이번 값은 직전 값으로 둔다.
            log.atError().addKeyValue(OPERATION, COUNT_OPERATION).addKeyValue(RESULT, "failure")
                    .addKeyValue("errorType", exception.getClass().getSimpleName())
                    .setCause(exception)
                    .log("실패한 AI 생성 작업 수를 세지 못했습니다.");
        }
    }
}
