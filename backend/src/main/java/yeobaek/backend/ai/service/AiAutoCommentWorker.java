package yeobaek.backend.ai.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "yeobaek.ai.worker-enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
class AiAutoCommentWorker {

    private final AiAutoCommentPlanner planner;
    private final AiAutoCommentJobs jobs;
    private final AiAutoCommentJobProcessor processor;

    @Scheduled(fixedDelay = 500, scheduler = "aiAutoCommentScheduler")
    public void planNext() {
        try {
            planner.planNextInvitation();
            planner.claimProgressChange().ifPresent(planner::planForProgress);
        } catch (RuntimeException exception) {
            // 소비한 진도 변경은 다음 진도 갱신 때 다시 들어온다.
            log.atWarn().addKeyValue("errorType", exception.getClass().getSimpleName())
                    .log("AI 자동 댓글 계획에 실패했습니다.");
        }
    }

    @Scheduled(fixedDelay = 500, scheduler = "aiAutoCommentScheduler")
    public void processNext() {
        jobs.claimPendingJob().ifPresent(processor::process);
    }
}
