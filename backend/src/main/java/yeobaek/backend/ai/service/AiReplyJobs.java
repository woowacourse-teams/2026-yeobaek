package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.repository.AiReplyJobRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiReplyJobs {

    private static final String RECOVER_OPERATION = "aiReply.recoverExpiredJob";

    private final AiReplyJobRepository jobs;

    @Transactional
    public void enqueue(Long clubId, Long questionCommentId, Long questionWriterId, Long participantId) {
        jobs.save(new AiReplyJob(clubId, questionCommentId, questionWriterId, participantId, LocalDateTime.now()));
    }

    @Transactional
    public void cancelForQuestion(Long questionCommentId) {
        jobs.cancelForQuestion(questionCommentId);
    }

    @Transactional
    public int cancelForParticipant(Long participantId) {
        return jobs.cancelForParticipant(participantId);
    }

    @Transactional
    public Optional<Work> claimPendingJob() {
        // DB는 마이크로초까지 저장하므로, DB가 만료로 고른 작업을 엔티티도 만료로 판단하도록 정밀도를 맞춘다.
        LocalDateTime now = LocalDateTime.now().truncatedTo(ChronoUnit.MICROS);
        Optional<Work> recovered = recoverExpiredJob(now);
        if (recovered.isPresent()) {
            return recovered;
        }
        return jobs.findNextPendingForUpdate(now).map(job -> work(job, job.startProcessing(now)));
    }

    private Optional<Work> recoverExpiredJob(LocalDateTime now) {
        Optional<AiReplyJob> expired = jobs.findNextExpiredForUpdate(now);
        while (expired.isPresent()) {
            AiReplyJob job = expired.orElseThrow();
            Optional<AiGenerationAttempts> attempts = job.recover(now);
            if (attempts.isPresent()) {
                recoveryLog(log.atWarn(), job, "recovered").log("처리 기한이 지난 AI 답변 작업을 다시 처리합니다.");
                return Optional.of(work(job, attempts.orElseThrow()));
            }
            recoveryLog(log.atError(), job, "failure").log("처리 기한이 지난 AI 답변 작업을 더 복구하지 않고 실패로 기록합니다.");
            // 같은 트랜잭션이 잠근 행은 SKIP LOCKED로 건너뛰지 않으므로, 실패를 반영한 뒤 다음 작업을 찾는다.
            jobs.flush();
            expired = jobs.findNextExpiredForUpdate(now);
        }
        return Optional.empty();
    }

    private LoggingEventBuilder recoveryLog(LoggingEventBuilder level, AiReplyJob job, String result) {
        return level.addKeyValue(OPERATION, RECOVER_OPERATION).addKeyValue(RESULT, result)
                .addKeyValue("aiReplyJobId", job.getId())
                .addKeyValue("questionCommentId", job.getQuestionCommentId())
                .addKeyValue("jobStatus", job.getStatus().name())
                .addKeyValue("recoveries", job.getClaim().getRecoveries())
                .addKeyValue("consecutiveFailures", job.getConsecutiveFailures());
    }

    private Work work(AiReplyJob job, AiGenerationAttempts attempts) {
        return new Work(job.getId(), job.getClaim().getCount(), job.getQuestionCommentId(), job.getAiParticipantId(),
                attempts);
    }

    boolean lockProcessing(Work work) {
        return jobs.findStatusForUpdate(work.id(), work.claimCount())
                .filter(AiReplyJob.Status.PROCESSING.name()::equals)
                .isPresent();
    }

    @Transactional
    void succeed(Work work, Long replyCommentId) {
        jobs.succeed(work.id(), work.claimCount(), replyCommentId);
    }

    @Transactional
    boolean fail(Work work) {
        return jobs.finishProcessing(work.id(), work.claimCount(), AiReplyJob.Status.FAILED) > 0;
    }

    @Transactional
    boolean scheduleRetry(Work work, LocalDateTime nextAttemptAt) {
        return jobs.scheduleRetry(work.id(), work.claimCount(), nextAttemptAt) > 0;
    }

    @Transactional
    void cancel(Work work) {
        jobs.finishProcessing(work.id(), work.claimCount(), AiReplyJob.Status.CANCELLED);
    }

    // claimCount는 이 처리가 작업을 가져간 차례다. 처리 기한이 지나 다른 처리가 가져간 뒤에는 이 처리의 결과를 반영하지 않는다.
    public record Work(Long id, int claimCount, Long questionCommentId, Long aiParticipantId,
                       AiGenerationAttempts attempts) {
    }
}
