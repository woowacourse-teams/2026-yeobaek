package yeobaek.backend.admin.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import yeobaek.backend.admin.dto.AdminAiAutoCommentJobDetailResponse;
import yeobaek.backend.admin.dto.AdminAiAutoCommentJobResponse;
import yeobaek.backend.admin.dto.AdminAiGenerationRequestResponse;
import yeobaek.backend.admin.dto.AdminAiJobSubmissionResponse;
import yeobaek.backend.admin.dto.AdminAiReplyJobDetailResponse;
import yeobaek.backend.admin.dto.AdminAiReplyJobResponse;
import yeobaek.backend.admin.dto.AdminAiUnusableOutputResponse;
import yeobaek.backend.admin.dto.AdminFailedAiJobsResponse;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.service.AiAutoCommentJobProcessor;
import yeobaek.backend.ai.service.AiAutoCommentJobs;
import yeobaek.backend.ai.service.AiGenerationRequest;
import yeobaek.backend.ai.service.AiReplyJobProcessor;
import yeobaek.backend.ai.service.AiReplyJobs;
import yeobaek.backend.ai.service.AiUnusableOutputRecords;

@Service
@RequiredArgsConstructor
public class AdminAiJobService {

    private final AiReplyJobs replyJobs;
    private final AiReplyJobProcessor replyProcessor;
    private final AiAutoCommentJobs autoCommentJobs;
    private final AiAutoCommentJobProcessor autoCommentProcessor;
    private final AiUnusableOutputRecords unusableOutputs;

    public AdminFailedAiJobsResponse findFailed() {
        return new AdminFailedAiJobsResponse(
                replyJobs.findFailed().stream().map(AdminAiReplyJobResponse::of).toList(),
                autoCommentJobs.findFailed().stream().map(AdminAiAutoCommentJobResponse::of).toList());
    }

    public AdminAiReplyJobDetailResponse findReplyJob(Long jobId) {
        AiReplyJob job = replyJobs.get(jobId);
        AiGenerationRequest request = replyProcessor.requestOf(job);
        return new AdminAiReplyJobDetailResponse(AdminAiReplyJobResponse.of(job),
                AdminAiGenerationRequestResponse.of(request),
                request.cancelReason(),
                unusableOutputs.ofReplyJob(jobId).stream().map(AdminAiUnusableOutputResponse::of).toList());
    }

    public AdminAiAutoCommentJobDetailResponse findAutoCommentJob(Long jobId) {
        AiAutoCommentJob job = autoCommentJobs.get(jobId);
        AiGenerationRequest request = autoCommentProcessor.requestOf(job);
        return new AdminAiAutoCommentJobDetailResponse(AdminAiAutoCommentJobResponse.of(job),
                AdminAiGenerationRequestResponse.of(request),
                request.cancelReason(),
                unusableOutputs.ofAutoCommentJob(jobId).stream().map(AdminAiUnusableOutputResponse::of).toList());
    }

    public void retryReplyJob(Long jobId) {
        replyJobs.reopen(jobId);
    }

    public void retryAutoCommentJob(Long jobId) {
        autoCommentJobs.reopen(jobId);
    }

    public AdminAiJobSubmissionResponse submitReply(Long jobId, String responseText) {
        return AdminAiJobSubmissionResponse.of(replyProcessor.submit(jobId, responseText));
    }

    public AdminAiJobSubmissionResponse submitAutoComment(Long jobId, String responseText) {
        return AdminAiJobSubmissionResponse.of(autoCommentProcessor.submit(jobId, responseText));
    }
}
