package yeobaek.backend.admin.controller;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yeobaek.backend.admin.dto.AdminAiAutoCommentJobDetailResponse;
import yeobaek.backend.admin.dto.AdminAiJobResponseSubmitRequest;
import yeobaek.backend.admin.dto.AdminAiJobSubmissionResponse;
import yeobaek.backend.admin.dto.AdminAiReplyJobDetailResponse;
import yeobaek.backend.admin.dto.AdminFailedAiJobsResponse;
import yeobaek.backend.admin.service.AdminAiJobService;

@Tag(name = "관리자")
@SecurityRequirement(name = "adminToken")
@RestController
@RequiredArgsConstructor
@Slf4j
public class AdminAiJobController {

    private static final String JOB_ID = "jobId";
    private static final String RETRY_DESCRIPTION = "실패(FAILED)한 작업만 처음 접수된 상태로 되돌린다. "
            + "재시도 기한과 서버 중단 복구 횟수를 새로 적용받는다.";
    private static final String SUBMIT_DESCRIPTION = "실패(FAILED)한 작업에만 받는다. 다른 AI 서비스가 같은 요청에 돌려준 응답 원문을 "
            + "워커와 같은 규칙으로 검증해 AI 댓글로 게시하고 작업을 완료한다. "
            + "질문 삭제나 AI 추방으로 게시할 수 없으면 작업을 취소한다.";

    private final AdminAiJobService jobService;

    @Operation(summary = "실패한 AI 생성 작업 목록 조회", description = "관리자 대응을 기다리는 답변·자동 댓글 작업을 ID 순으로 반환한다.")
    @GetMapping("/api/admin/ai-jobs/failed")
    public AdminFailedAiJobsResponse findFailed() {
        log.atInfo().addKeyValue(OPERATION, "admin.aiJob.findFailed").log("관리자 실패 AI 작업 목록 API 처리를 시작합니다.");
        AdminFailedAiJobsResponse response = jobService.findFailed();
        log.atInfo().addKeyValue(OPERATION, "admin.aiJob.findFailed").addKeyValue(RESULT, SUCCESS)
                .addKeyValue("replyJobCount", response.replyJobs().size())
                .addKeyValue("autoCommentJobCount", response.autoCommentJobs().size())
                .log("관리자 실패 AI 작업 목록 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 답변 작업 상세 조회", description = "작업 값과 워커가 OpenAI에 보내는 요청 본문을 반환한다.")
    @GetMapping("/api/admin/ai-reply-jobs/{jobId}")
    public AdminAiReplyJobDetailResponse findReplyJob(@PathVariable Long jobId) {
        logStart("admin.aiReplyJob.find", jobId, "관리자 AI 답변 작업 조회 API 처리를 시작합니다.");
        AdminAiReplyJobDetailResponse response = jobService.findReplyJob(jobId);
        logCompletion("admin.aiReplyJob.find", jobId, "관리자 AI 답변 작업 조회 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 답변 작업 재처리", description = RETRY_DESCRIPTION)
    @PostMapping("/api/admin/ai-reply-jobs/{jobId}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retryReplyJob(@PathVariable Long jobId) {
        logStart("admin.aiReplyJob.retry", jobId, "관리자 AI 답변 작업 재처리 API 처리를 시작합니다.");
        jobService.retryReplyJob(jobId);
        logCompletion("admin.aiReplyJob.retry", jobId, "관리자 AI 답변 작업 재처리 API 처리를 완료했습니다.");
    }

    @Operation(summary = "AI 답변 응답 제출", description = SUBMIT_DESCRIPTION)
    @PostMapping("/api/admin/ai-reply-jobs/{jobId}/response")
    public AdminAiJobSubmissionResponse submitReply(@PathVariable Long jobId,
                                                    @Valid @RequestBody AdminAiJobResponseSubmitRequest request) {
        logStart("admin.aiReplyJob.submitResponse", jobId, "관리자 AI 답변 응답 제출 API 처리를 시작합니다.");
        AdminAiJobSubmissionResponse response = jobService.submitReply(jobId, request.responseText());
        logCompletion("admin.aiReplyJob.submitResponse", jobId, "관리자 AI 답변 응답 제출 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 자동 댓글 작업 상세 조회", description = "작업 값과 워커가 OpenAI에 보내는 요청 본문을 반환한다.")
    @GetMapping("/api/admin/ai-auto-comment-jobs/{jobId}")
    public AdminAiAutoCommentJobDetailResponse findAutoCommentJob(@PathVariable Long jobId) {
        logStart("admin.aiAutoCommentJob.find", jobId, "관리자 AI 자동 댓글 작업 조회 API 처리를 시작합니다.");
        AdminAiAutoCommentJobDetailResponse response = jobService.findAutoCommentJob(jobId);
        logCompletion("admin.aiAutoCommentJob.find", jobId, "관리자 AI 자동 댓글 작업 조회 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 자동 댓글 작업 재처리", description = RETRY_DESCRIPTION)
    @PostMapping("/api/admin/ai-auto-comment-jobs/{jobId}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void retryAutoCommentJob(@PathVariable Long jobId) {
        logStart("admin.aiAutoCommentJob.retry", jobId, "관리자 AI 자동 댓글 작업 재처리 API 처리를 시작합니다.");
        jobService.retryAutoCommentJob(jobId);
        logCompletion("admin.aiAutoCommentJob.retry", jobId, "관리자 AI 자동 댓글 작업 재처리 API 처리를 완료했습니다.");
    }

    @Operation(summary = "AI 자동 댓글 응답 제출", description = SUBMIT_DESCRIPTION)
    @PostMapping("/api/admin/ai-auto-comment-jobs/{jobId}/response")
    public AdminAiJobSubmissionResponse submitAutoComment(@PathVariable Long jobId,
                                                          @Valid @RequestBody AdminAiJobResponseSubmitRequest request) {
        logStart("admin.aiAutoCommentJob.submitResponse", jobId, "관리자 AI 자동 댓글 응답 제출 API 처리를 시작합니다.");
        AdminAiJobSubmissionResponse response = jobService.submitAutoComment(jobId, request.responseText());
        logCompletion("admin.aiAutoCommentJob.submitResponse", jobId,
                "관리자 AI 자동 댓글 응답 제출 API 처리를 완료했습니다.");
        return response;
    }

    private void logStart(String operation, Long jobId, String message) {
        log.atInfo().addKeyValue(OPERATION, operation).addKeyValue(JOB_ID, jobId).log(message);
    }

    private void logCompletion(String operation, Long jobId, String message) {
        log.atInfo().addKeyValue(OPERATION, operation).addKeyValue(RESULT, SUCCESS).addKeyValue(JOB_ID, jobId)
                .log(message);
    }
}
