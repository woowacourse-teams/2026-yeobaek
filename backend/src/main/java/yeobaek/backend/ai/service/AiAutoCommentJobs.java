package yeobaek.backend.ai.service;

import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.repository.AiAutoCommentJobRepository;
import yeobaek.backend.book.domain.vo.PassageRange;

@Service
@RequiredArgsConstructor
public class AiAutoCommentJobs {

    private final AiAutoCommentJobRepository jobs;

    @Transactional
    public int cancelForParticipant(Long participantId) {
        return jobs.cancelForParticipant(participantId);
    }

    @Transactional
    public Optional<Work> claimPendingJob() {
        LocalDateTime now = LocalDateTime.now();
        return jobs.findNextPendingForUpdate(now).map(job -> {
            AiGenerationAttempts attempts = job.startProcessing(now);
            return new Work(job.getId(), job.getAiParticipantId(), job.range(), attempts);
        });
    }

    boolean lockProcessing(Long jobId) {
        return jobs.findStatusForUpdate(jobId)
                .filter(AiAutoCommentJob.Status.PROCESSING.name()::equals)
                .isPresent();
    }

    @Transactional
    void succeed(Long jobId, Long commentId) {
        jobs.succeed(jobId, commentId);
    }

    @Transactional
    boolean fail(Long jobId) {
        return jobs.finishProcessing(jobId, AiAutoCommentJob.Status.FAILED) > 0;
    }

    @Transactional
    boolean scheduleRetry(Long jobId, LocalDateTime nextAttemptAt) {
        return jobs.scheduleRetry(jobId, nextAttemptAt) > 0;
    }

    @Transactional
    void cancel(Long jobId) {
        jobs.finishProcessing(jobId, AiAutoCommentJob.Status.CANCELLED);
    }

    public record Work(Long id, Long aiParticipantId, PassageRange range, AiGenerationAttempts attempts) {
    }
}
