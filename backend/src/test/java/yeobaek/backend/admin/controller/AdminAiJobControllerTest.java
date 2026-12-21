package yeobaek.backend.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.admin.dto.AdminAiAutoCommentJobDetailResponse;
import yeobaek.backend.admin.dto.AdminAiAutoCommentJobResponse;
import yeobaek.backend.admin.dto.AdminAiGenerationRequestResponse;
import yeobaek.backend.admin.dto.AdminAiJobSubmissionResponse;
import yeobaek.backend.admin.dto.AdminAiReplyJobDetailResponse;
import yeobaek.backend.admin.dto.AdminAiReplyJobResponse;
import yeobaek.backend.admin.dto.AdminAiUnusableOutputResponse;
import yeobaek.backend.admin.dto.AdminFailedAiJobsResponse;
import yeobaek.backend.admin.service.AdminAiJobService;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ControllerTest;
import yeobaek.backend.support.ErrorCode;

@WebMvcTest(AdminAiJobController.class)
@TestPropertySource(properties = "admin.token=controller-test-token")
class AdminAiJobControllerTest extends ControllerTest {

    private static final String TOKEN = "controller-test-token";
    private static final long JOB_ID = 7L;
    private static final LocalDateTime FIRST_ATTEMPTED_AT = LocalDateTime.of(2026, 12, 19, 9, 0);
    private static final AdminAiReplyJobResponse REPLY_JOB = new AdminAiReplyJobResponse(
            JOB_ID, "FAILED", 1L, 2L, 3L, null, FIRST_ATTEMPTED_AT, 4, 3, 5, true);
    private static final AdminAiAutoCommentJobResponse AUTO_COMMENT_JOB = new AdminAiAutoCommentJobResponse(
            8L, "FAILED", 3L, 10, 12, null, FIRST_ATTEMPTED_AT, 1, 0, 1, false);

    @MockitoBean
    private AdminAiJobService jobService;

    @Test
    @DisplayName("실패한 답변·자동 댓글 작업 목록의 모든 필드를 반환한다")
    void findFailed() throws Exception {
        given(jobService.findFailed()).willReturn(
                new AdminFailedAiJobsResponse(List.of(REPLY_JOB), List.of(AUTO_COMMENT_JOB)));

        mockMvc.perform(get("/api/admin/ai-jobs/failed").header("X-Admin-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.replyJobs.length()").value(1))
                .andExpect(jsonPath("$.replyJobs[0].jobId").value((int) JOB_ID))
                .andExpect(jsonPath("$.replyJobs[0].status").value("FAILED"))
                .andExpect(jsonPath("$.replyJobs[0].clubId").value(1))
                .andExpect(jsonPath("$.replyJobs[0].questionCommentId").value(2))
                .andExpect(jsonPath("$.replyJobs[0].aiParticipantId").value(3))
                .andExpect(jsonPath("$.replyJobs[0].replyCommentId").value(nullValue()))
                .andExpect(jsonPath("$.replyJobs[0].firstAttemptedAt").value("2026-12-19T09:00:00"))
                .andExpect(jsonPath("$.replyJobs[0].consecutiveFailures").value(4))
                .andExpect(jsonPath("$.replyJobs[0].recoveries").value(3))
                .andExpect(jsonPath("$.replyJobs[0].claimCount").value(5))
                .andExpect(jsonPath("$.replyJobs[0].recoveryLimitReached").value(true))
                .andExpect(jsonPath("$.autoCommentJobs.length()").value(1))
                .andExpect(jsonPath("$.autoCommentJobs[0].jobId").value(8))
                .andExpect(jsonPath("$.autoCommentJobs[0].status").value("FAILED"))
                .andExpect(jsonPath("$.autoCommentJobs[0].aiParticipantId").value(3))
                .andExpect(jsonPath("$.autoCommentJobs[0].fromPassageSequence").value(10))
                .andExpect(jsonPath("$.autoCommentJobs[0].toPassageSequence").value(12))
                .andExpect(jsonPath("$.autoCommentJobs[0].commentId").value(nullValue()))
                .andExpect(jsonPath("$.autoCommentJobs[0].firstAttemptedAt").value("2026-12-19T09:00:00"))
                .andExpect(jsonPath("$.autoCommentJobs[0].consecutiveFailures").value(1))
                .andExpect(jsonPath("$.autoCommentJobs[0].recoveries").value(0))
                .andExpect(jsonPath("$.autoCommentJobs[0].claimCount").value(1))
                .andExpect(jsonPath("$.autoCommentJobs[0].recoveryLimitReached").value(false));

        verify(jobService, times(1)).findFailed();
    }

    @Test
    @DisplayName("답변 작업 상세에 제공자와 무관한 생성 요청을 담아 반환한다")
    void findReplyJob() throws Exception {
        given(jobService.findReplyJob(JOB_ID)).willReturn(new AdminAiReplyJobDetailResponse(REPLY_JOB,
                new AdminAiGenerationRequestResponse("지시문", "입력", "출력 형식"), null,
                List.of(new AdminAiUnusableOutputResponse(LocalDateTime.of(2026, 12, 21, 9, 0), "OPENAI",
                        "gpt-4.1-mini", "AI 응답이 완료되지 않았습니다: max_output_tokens", "잘린 답"))));

        mockMvc.perform(get("/api/admin/ai-reply-jobs/{jobId}", JOB_ID).header("X-Admin-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.job.jobId").value((int) JOB_ID))
                .andExpect(jsonPath("$.generationRequest.instructions").value("지시문"))
                .andExpect(jsonPath("$.generationRequest.input").value("입력"))
                .andExpect(jsonPath("$.generationRequest.outputFormat").value("출력 형식"))
                .andExpect(jsonPath("$.cancelReason").value(nullValue()))
                .andExpect(jsonPath("$.unusableOutputs[0].provider").value("OPENAI"))
                .andExpect(jsonPath("$.unusableOutputs[0].output").value("잘린 답"));

        verify(jobService, times(1)).findReplyJob(JOB_ID);
    }

    @Test
    @DisplayName("생성할 대상이 없는 자동 댓글 작업은 생성 요청 대신 취소 사유를 반환한다")
    void findAutoCommentJobWithoutTarget() throws Exception {
        given(jobService.findAutoCommentJob(8L)).willReturn(
                new AdminAiAutoCommentJobDetailResponse(AUTO_COMMENT_JOB, null, "ai_expelled", List.of()));

        mockMvc.perform(get("/api/admin/ai-auto-comment-jobs/{jobId}", 8L).header("X-Admin-Token", TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.job.jobId").value(8))
                .andExpect(jsonPath("$.generationRequest").value(nullValue()))
                .andExpect(jsonPath("$.cancelReason").value("ai_expelled"));

        verify(jobService, times(1)).findAutoCommentJob(8L);
    }

    @Test
    @DisplayName("답변 작업 재처리를 요청하고 본문 없이 응답한다")
    void retryReplyJob() throws Exception {
        mockMvc.perform(post("/api/admin/ai-reply-jobs/{jobId}/retry", JOB_ID).header("X-Admin-Token", TOKEN))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(jobService, times(1)).retryReplyJob(JOB_ID);
    }

    @Test
    @DisplayName("자동 댓글 작업 재처리를 요청하고 본문 없이 응답한다")
    void retryAutoCommentJob() throws Exception {
        mockMvc.perform(post("/api/admin/ai-auto-comment-jobs/{jobId}/retry", 8L).header("X-Admin-Token", TOKEN))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(jobService, times(1)).retryAutoCommentJob(8L);
    }

    @Test
    @DisplayName("제출한 답변 응답 원문을 그대로 전달하고 게시 결과를 반환한다")
    void submitReply() throws Exception {
        given(jobService.submitReply(JOB_ID, "함께 생각해 봅시다."))
                .willReturn(new AdminAiJobSubmissionResponse("SUCCEEDED", 30L, null));

        mockMvc.perform(post("/api/admin/ai-reply-jobs/{jobId}/response", JOB_ID).header("X-Admin-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"responseText\":\"함께 생각해 봅시다.\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.jobStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.commentId").value(30))
                .andExpect(jsonPath("$.cancelReason").value(nullValue()));

        verify(jobService, times(1)).submitReply(JOB_ID, "함께 생각해 봅시다.");
    }

    @Test
    @DisplayName("제출한 자동 댓글 응답 원문을 그대로 전달하고 취소 결과를 반환한다")
    void submitAutoComment() throws Exception {
        String responseText = "{\"sentenceNumber\":1,\"content\":\"댓글\"}";
        given(jobService.submitAutoComment(8L, responseText))
                .willReturn(new AdminAiJobSubmissionResponse("CANCELLED", null, "ai_expelled"));

        mockMvc.perform(post("/api/admin/ai-auto-comment-jobs/{jobId}/response", 8L).header("X-Admin-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"responseText\":\"{\\\"sentenceNumber\\\":1,\\\"content\\\":\\\"댓글\\\"}\"}"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.jobStatus").value("CANCELLED"))
                .andExpect(jsonPath("$.commentId").value(nullValue()))
                .andExpect(jsonPath("$.cancelReason").value("ai_expelled"));

        verify(jobService, times(1)).submitAutoComment(8L, responseText);
    }

    @Test
    @DisplayName("빈 응답 원문은 서비스를 호출하지 않고 거절한다")
    void rejectBlankResponseText() throws Exception {
        mockMvc.perform(post("/api/admin/ai-reply-jobs/{jobId}/response", JOB_ID).header("X-Admin-Token", TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"responseText\":\"  \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(jobService);
    }

    @Test
    @DisplayName("서비스 예외를 그대로 전파한다")
    void propagateServiceException() throws Exception {
        var exception = new BadRequestException(ErrorCode.AI_JOB_NOT_FAILED, "실패한 AI 답변 작업이 아닙니다: PENDING");
        willThrow(exception).given(jobService).retryReplyJob(JOB_ID);

        var result = mockMvc.perform(post("/api/admin/ai-reply-jobs/{jobId}/retry", JOB_ID)
                        .header("X-Admin-Token", TOKEN))
                .andExpect(status().isBadRequest())
                .andReturn();

        assertThat(result.getResolvedException()).isSameAs(exception);
        verify(jobService, times(1)).retryReplyJob(JOB_ID);
    }
}
