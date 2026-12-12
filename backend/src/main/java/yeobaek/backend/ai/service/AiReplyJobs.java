package yeobaek.backend.ai.service;

import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.repository.AiReplyJobRepository;

@Service
@RequiredArgsConstructor
public class AiReplyJobs {

    private final AiReplyJobRepository jobs;

    @Transactional
    public void enqueue(Long clubId, Long questionCommentId, Long questionWriterId, Long participantId) {
        jobs.save(new AiReplyJob(clubId, questionCommentId, questionWriterId, participantId));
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
        return jobs.findNextPendingForUpdate().map(job -> {
            job.startProcessing();
            return new Work(job.getId(), job.getQuestionCommentId(), job.getAiParticipantId());
        });
    }

    boolean lockProcessing(Long jobId) {
        return jobs.findStatusForUpdate(jobId)
                .filter(AiReplyJob.Status.PROCESSING.name()::equals)
                .isPresent();
    }

    @Transactional
    void succeed(Long jobId, Long replyCommentId) {
        jobs.succeed(jobId, replyCommentId);
    }

    @Transactional
    boolean fail(Long jobId) {
        return jobs.finishProcessing(jobId, AiReplyJob.Status.FAILED) > 0;
    }

    @Transactional
    void cancel(Long jobId) {
        jobs.finishProcessing(jobId, AiReplyJob.Status.CANCELLED);
    }

    public record Work(Long id, Long questionCommentId, Long aiParticipantId) {
    }
}
