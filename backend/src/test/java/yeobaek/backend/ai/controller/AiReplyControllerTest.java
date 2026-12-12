package yeobaek.backend.ai.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.comment.dto.CommentResponseV2;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ControllerTest;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@WebMvcTest(AiReplyController.class)
class AiReplyControllerTest extends ControllerTest {

    private static final long MEMBER_ID = 1L;
    private static final long CLUB_ID = 10L;
    private static final long QUESTION_COMMENT_ID = 20L;
    private static final long REPLY_COMMENT_ID = 30L;
    private static final long AI_PARTICIPANT_ID = 40L;

    @MockitoBean
    private CommentService commentService;
    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @BeforeEach
    void authenticateMember() {
        givenValidMember(MEMBER_ID);
    }

    @Test
    @DisplayName("답변이 준비되면 AI 댓글의 전체 응답 계약을 반환한다")
    void returnsPublishedReply() throws Exception {
        var reply = new CommentResponseV2(REPLY_COMMENT_ID, null, "독서 친구", "함께 생각해 봅시다.",
                LocalDateTime.of(2026, 12, 2, 9, 0), null, false, 2, true,
                "AI", AI_PARTICIPANT_ID, "https://images.example/profile", null, null, null);
        given(commentService.findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID)).willReturn(Optional.of(reply));

        var pendingRequest = mockMvc.perform(get("/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply",
                        CLUB_ID, QUESTION_COMMENT_ID).header("X-Member-Id", Long.toString(MEMBER_ID)))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(pendingRequest))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.commentId").value(REPLY_COMMENT_ID))
                .andExpect(jsonPath("$.memberId").value((Object) null))
                .andExpect(jsonPath("$.nickname").value("독서 친구"))
                .andExpect(jsonPath("$.content").value("함께 생각해 봅시다."))
                .andExpect(jsonPath("$.createdAt").value("2026-12-02T09:00:00"))
                .andExpect(jsonPath("$.updatedAt").value((Object) null))
                .andExpect(jsonPath("$.mine").value(false))
                .andExpect(jsonPath("$.likeCount").value(2))
                .andExpect(jsonPath("$.likedByMe").value(true))
                .andExpect(jsonPath("$.writerType").value("AI"))
                .andExpect(jsonPath("$.aiParticipantId").value(AI_PARTICIPANT_ID))
                .andExpect(jsonPath("$.profileImageUrl").value("https://images.example/profile"))
                .andExpect(jsonPath("$.questionTargetAiParticipantId").value((Object) null))
                .andExpect(jsonPath("$.questionTargetName").value((Object) null))
                .andExpect(jsonPath("$.aiReplyStatus").value((Object) null));

        verify(commentService, times(1)).findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID);
        verify(analyticsTracker).track(MEMBER_ID,
                AnalyticsEvent.aiReplyView(CLUB_ID, QUESTION_COMMENT_ID, REPLY_COMMENT_ID));
    }

    @Test
    @DisplayName("답변을 기다리던 비동기 요청이 만료되면 본문 없는 204를 반환한다")
    void returnsNoContentWhenWaitExpires() throws Exception {
        given(commentService.findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID)).willReturn(Optional.empty());

        var pendingRequest = mockMvc.perform(get("/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply",
                        CLUB_ID, QUESTION_COMMENT_ID).header("X-Member-Id", Long.toString(MEMBER_ID)))
                .andExpect(request().asyncStarted())
                .andReturn();

        pendingRequest.getAsyncResult(20_000L);
        mockMvc.perform(asyncDispatch(pendingRequest))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
    }

    @Test
    @DisplayName("답변 대기가 중단돼도 오류 대신 본문 없는 204를 반환하고 답변 조회 이벤트는 남기지 않는다")
    void returnsNoContentWhenPollingIsInterrupted() throws Exception {
        given(commentService.findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID)).willAnswer(invocation -> {
            Thread.currentThread().interrupt();
            return Optional.empty();
        });

        var pendingRequest = mockMvc.perform(get("/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply",
                        CLUB_ID, QUESTION_COMMENT_ID).header("X-Member-Id", Long.toString(MEMBER_ID)))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(pendingRequest))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(commentService, times(1)).findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID);
        verifyNoInteractions(analyticsTracker);
    }

    @Test
    @DisplayName("비동기 조회 중 서비스 예외가 발생해도 동일 예외를 전달한다")
    void propagatesLookupFailure() throws Exception {
        var failure = new BadRequestException(ErrorCode.AI_REPLY_CANCELLED, "답변 생성이 취소되었습니다.");
        given(commentService.findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID)).willThrow(failure);

        var pendingRequest = mockMvc.perform(get("/api/clubs/{clubId}/comments/{questionCommentId}/ai-reply",
                        CLUB_ID, QUESTION_COMMENT_ID).header("X-Member-Id", Long.toString(MEMBER_ID)))
                .andExpect(request().asyncStarted())
                .andReturn();

        mockMvc.perform(asyncDispatch(pendingRequest))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertThat(result.getResolvedException()).isSameAs(failure));

        verify(commentService, times(1)).findAiReply(MEMBER_ID, CLUB_ID, QUESTION_COMMENT_ID);
    }
}
