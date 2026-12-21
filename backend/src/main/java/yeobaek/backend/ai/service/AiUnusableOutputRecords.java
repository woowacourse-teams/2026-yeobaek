package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiUnusableOutput;
import yeobaek.backend.ai.repository.AiUnusableOutputRepository;

@Component
@Slf4j
@RequiredArgsConstructor
public class AiUnusableOutputRecords {

    // 알림을 받고 원인을 살펴보기에 충분한 기간만 둔다. 지운 질문에서 나온 출력도 이 기간이 지나면 남지 않는다.
    static final Duration RETENTION = Duration.ofDays(30);
    private static final String RECORD_OPERATION = "aiUnusableOutput.record";
    private static final String PURGE_OPERATION = "aiUnusableOutput.purge";

    private final AiUnusableOutputRepository outputs;

    void recordReply(Long jobId, RuntimeException exception) {
        unusableOutput(exception).ifPresent(failure -> save(AiUnusableOutput.ofReplyJob(jobId, failure.getProvider(),
                failure.getModel(), failure.getMessage(), failure.getOutput(), LocalDateTime.now())));
    }

    void recordAutoComment(Long jobId, RuntimeException exception) {
        unusableOutput(exception).ifPresent(failure -> save(AiUnusableOutput.ofAutoCommentJob(jobId,
                failure.getProvider(), failure.getModel(), failure.getMessage(), failure.getOutput(),
                LocalDateTime.now())));
    }

    @Transactional(readOnly = true)
    public List<AiUnusableOutput> ofReplyJob(Long jobId) {
        return outputs.findByReplyJobIdOrderByIdAsc(jobId);
    }

    @Transactional(readOnly = true)
    public List<AiUnusableOutput> ofAutoCommentJob(Long jobId) {
        return outputs.findByAutoCommentJobIdOrderByIdAsc(jobId);
    }

    @Scheduled(cron = "0 0 4 * * *", scheduler = "aiUnusableOutputScheduler")
    @Transactional
    public void purge() {
        int deleted = outputs.deleteCreatedBefore(LocalDateTime.now().minus(RETENTION));
        log.atInfo().addKeyValue(OPERATION, PURGE_OPERATION).addKeyValue(RESULT, "success")
                .addKeyValue("deleted", deleted)
                .log("보관 기간이 지난 AI 모델 출력 실패 기록을 지웠습니다.");
    }

    private static Optional<AiGenerationException> unusableOutput(RuntimeException exception) {
        if (exception instanceof AiGenerationException generation
                && generation.getFailure() == AiGenerationFailure.UNUSABLE_OUTPUT
                && generation.getProvider() != null) {
            return Optional.of(generation);
        }
        return Optional.empty();
    }

    // 기록하지 못해도 작업의 재시도·실패 처리는 이어 간다.
    private void save(AiUnusableOutput output) {
        try {
            outputs.save(output);
        } catch (RuntimeException exception) {
            log.atError().addKeyValue(OPERATION, RECORD_OPERATION).addKeyValue(RESULT, "failure")
                    .addKeyValue("errorType", exception.getClass().getSimpleName())
                    .setCause(exception)
                    .log("AI 모델 출력 실패 기록을 남기지 못했습니다.");
        }
    }
}
