package yeobaek.backend.admin.dto;

import java.util.List;

public record AdminFailedAiJobsResponse(
        List<AdminAiReplyJobResponse> replyJobs,
        List<AdminAiAutoCommentJobResponse> autoCommentJobs
) {
}
