package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.spi.LoggingEventBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiUnusableOutputs;
import yeobaek.backend.ai.repository.AiAutoCommentJobRepository;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.NotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiAutoCommentJobs {

    private static final String RECOVER_OPERATION = "aiAutoComment.recoverExpiredJob";

    private final AiAutoCommentJobRepository jobs;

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
        Optional<AiAutoCommentJob> expired = jobs.findNextExpiredForUpdate(now);
        while (expired.isPresent()) {
            AiAutoCommentJob job = expired.orElseThrow();
            Optional<AiGenerationAttempts> attempts = job.recover(now);
            if (attempts.isPresent()) {
                recoveryLog(log.atWarn(), job, "recovered").log("처리 기한이 지난 AI 자동 댓글 작업을 다시 처리합니다.");
                return Optional.of(work(job, attempts.orElseThrow()));
            }
            recoveryLog(log.atError(), job, "failure")
                    .log("처리 기한이 지난 AI 자동 댓글 작업을 더 복구하지 않고 실패로 기록합니다.");
            // 같은 트랜잭션이 잠근 행은 SKIP LOCKED로 건너뛰지 않으므로, 실패를 반영한 뒤 다음 작업을 찾는다.
            jobs.flush();
            expired = jobs.findNextExpiredForUpdate(now);
        }
        return Optional.empty();
    }

    private LoggingEventBuilder recoveryLog(LoggingEventBuilder level, AiAutoCommentJob job, String result) {
        return level.addKeyValue(OPERATION, RECOVER_OPERATION).addKeyValue(RESULT, result)
                .addKeyValue("aiAutoCommentJobId", job.getId())
                .addKeyValue("aiParticipantId", job.getAiParticipantId())
                .addKeyValue("jobStatus", job.getStatus().name())
                .addKeyValue("recoveries", job.getClaim().getRecoveries())
                .addKeyValue("consecutiveFailures", job.getConsecutiveFailures());
    }

    private Work work(AiAutoCommentJob job, AiGenerationAttempts attempts) {
        return new Work(job.getId(), job.getClaim().getCount(), job.getAiParticipantId(), job.range(), attempts);
    }

    @Transactional(readOnly = true)
    public List<AiAutoCommentJob> findFailed() {
        return jobs.findAllByStatusOrderByIdAsc(AiAutoCommentJob.Status.FAILED);
    }

    @Transactional(readOnly = true)
    public long countFailed() {
        return jobs.countByStatus(AiAutoCommentJob.Status.FAILED);
    }

    @Transactional(readOnly = true)
    public AiAutoCommentJob get(Long jobId) {
        return jobs.findById(jobId).orElseThrow(() -> notFound(jobId));
    }

    @Transactional
    public void reopen(Long jobId) {
        AiAutoCommentJob job = jobs.findByIdForUpdate(jobId).orElseThrow(() -> notFound(jobId));
        if (!job.isFailed()) {
            throw notFailed(job);
        }
        job.reopen(LocalDateTime.now().truncatedTo(ChronoUnit.MICROS));
    }

    @Transactional(readOnly = true)
    Work failedWork(Long jobId) {
        AiAutoCommentJob job = get(jobId);
        if (!job.isFailed()) {
            throw notFailed(job);
        }
        return work(job, new AiGenerationAttempts(job.getFirstAttemptedAt(), job.getConsecutiveFailures(),
                job.getUnusableOutputs()));
    }

    BadRequestException notFailed(Long jobId, AiAutoCommentJob.Status status) {
        return new BadRequestException(ErrorCode.AI_JOB_NOT_FAILED, "실패한 AI 자동 댓글 작업이 아닙니다: " + status,
                Map.of("aiAutoCommentJobId", String.valueOf(jobId), "jobStatus", status.name()));
    }

    private BadRequestException notFailed(AiAutoCommentJob job) {
        return notFailed(job.getId(), job.getStatus());
    }

    private NotFoundException notFound(Long jobId) {
        return new NotFoundException(ErrorCode.AI_AUTO_COMMENT_JOB_NOT_FOUND, "AI 자동 댓글 작업을 찾을 수 없습니다.",
                Map.of("aiAutoCommentJobId", String.valueOf(jobId)));
    }

    // 두 처리가 같은 요청을 독립적으로 생성했으므로, 성공한 결과는 지금 작업을 맡은 처리가 아니어도 게시한다.
    // 다른 처리가 먼저 게시했거나 취소된 작업이 아니면, 실패·거절이나 재시도 대기로 바뀐 작업에도 게시할 수 있다.
    AiAutoCommentJob.Status lockForPublication(Work work) {
        return jobs.findStatusForUpdate(work.id())
                .map(AiAutoCommentJob.Status::valueOf)
                .orElse(AiAutoCommentJob.Status.CANCELLED);
    }

    @Transactional
    void succeed(Work work, Long commentId, AiGenerationOrigin origin) {
        jobs.succeed(work.id(), commentId, origin.source(), origin.model());
    }

    // 실패와 재시도 예약은 지금 작업을 맡은 처리만 기록한다. 늦은 실패가 이어받은 처리의 진행을 뒤집지 않게 한다.
    @Transactional
    boolean fail(Work work) {
        return jobs.fail(work.id(), work.claimCount()) > 0;
    }

    @Transactional
    boolean reject(Work work) {
        return jobs.reject(work.id(), work.claimCount()) > 0;
    }

    @Transactional(readOnly = true)
    AiAutoCommentJob.Status statusOf(Work work) {
        return jobs.findStatusById(work.id()).orElse(AiAutoCommentJob.Status.CANCELLED);
    }

    @Transactional
    boolean scheduleRetry(Work work, LocalDateTime nextAttemptAt, AiGenerationException failure) {
        AiUnusableOutputs unusableOutputs = AiGenerationException.countUnusableOutput(failure,
                work.attempts().unusableOutputs());
        return jobs.scheduleRetry(work.id(), work.claimCount(), nextAttemptAt, unusableOutputs) > 0;
    }

    @Transactional
    void cancel(Work work) {
        jobs.cancelUnpublished(work.id());
    }

    // claimCount는 이 처리가 작업을 가져간 차례다. 처리 기한이 지나 다른 처리가 가져간 뒤에는 이 처리의 실패를 반영하지 않는다.
    public record Work(Long id, int claimCount, Long aiParticipantId, PassageRange range,
                       AiGenerationAttempts attempts) {
    }
}
