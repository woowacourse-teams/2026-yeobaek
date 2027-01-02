package yeobaek.backend.comment.controller;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.dto.CommentResponse;
import yeobaek.backend.comment.dto.CommentResponseV2;
import yeobaek.backend.comment.dto.CommentResponseV2.AiReplyStatus;
import yeobaek.backend.comment.dto.CommentsResponseV2;
import yeobaek.backend.comment.service.CommentService;
import yeobaek.backend.support.ControllerTest;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@WebMvcTest(CommentController.class)
class AiQuestionCommentControllerTest extends ControllerTest {

    private static final long MEMBER_ID = 2L;
    private static final long COMMENT_ID = 9L;
    private static final long CLUB_ID = 10L;
    private static final long SENTENCE_ID = 1042L;
    private static final long AI_PARTICIPANT_ID = 5L;

    @MockitoBean
    private CommentService commentService;
    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @Test
    @DisplayName("기존 댓글 작성은 회원 댓글의 기존 응답 필드만 반환한다")
    void legacyCreationRetainsMemberCommentContract() throws Exception {
        givenValidMember(MEMBER_ID);
        var response = new CommentResponse(COMMENT_ID, MEMBER_ID, "독자", "감상", LocalDateTime.of(2026, 12, 2, 9, 0),
                null, true, 0, false);
        given(commentService.create(MEMBER_ID, CLUB_ID, SENTENCE_ID, new CommentContent("감상"))).willReturn(response);

        mockMvc.perform(post("/api/clubs/{clubId}/sentences/{sentenceId}/comments", CLUB_ID, SENTENCE_ID)
                        .header("X-Member-Id", Long.toString(MEMBER_ID)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"감상\"}"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.commentId").value(COMMENT_ID))
                .andExpect(jsonPath("$.memberId").value(MEMBER_ID))
                .andExpect(jsonPath("$.nickname").value("독자"))
                .andExpect(jsonPath("$.content").value("감상"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-02T09:00:00"))
                .andExpect(jsonPath("$.updatedAt").value((Object) null))
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.likeCount").value(0))
                .andExpect(jsonPath("$.likedByMe").value(false))
                .andExpect(jsonPath("$.writerType").doesNotExist())
                .andExpect(jsonPath("$.aiParticipantId").doesNotExist())
                .andExpect(jsonPath("$.questionTargetAiParticipantId").doesNotExist())
                .andExpect(jsonPath("$.aiReplyStatus").doesNotExist());

        verify(commentService, times(1)).create(MEMBER_ID, CLUB_ID, SENTENCE_ID, new CommentContent("감상"));
    }

    @Test
    @DisplayName("AI 질문 대상을 서비스에 전달하고 질문 댓글의 응답 필드를 반환한다")
    void questionTargetIsPassedToServiceAndIncludedInCreatedComment() throws Exception {
        givenValidMember(MEMBER_ID);
        var createdAt = LocalDateTime.of(2026, 12, 2, 9, 0);
        var response = new CommentResponseV2(COMMENT_ID, MEMBER_ID, "질문자", "왜일까요?", createdAt, null,
                true, 0, false, "MEMBER", null, null, AI_PARTICIPANT_ID, "소크라테스", AiReplyStatus.PENDING);
        given(commentService.createV2(MEMBER_ID, CLUB_ID, SENTENCE_ID, new CommentContent("왜일까요?"),
                AI_PARTICIPANT_ID)).willReturn(response);

        mockMvc.perform(post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comments", CLUB_ID, SENTENCE_ID)
                        .header("X-Member-Id", Long.toString(MEMBER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"왜일까요?\",\"questionTargetAiParticipantId\":%d}"
                                .formatted(AI_PARTICIPANT_ID)))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.commentId").value(COMMENT_ID))
                .andExpect(jsonPath("$.memberId").value(MEMBER_ID))
                .andExpect(jsonPath("$.nickname").value("질문자"))
                .andExpect(jsonPath("$.content").value("왜일까요?"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-02T09:00:00"))
                .andExpect(jsonPath("$.updatedAt").value((Object) null))
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.likeCount").value(0))
                .andExpect(jsonPath("$.likedByMe").value(false))
                .andExpect(jsonPath("$.writerType").value("MEMBER"))
                .andExpect(jsonPath("$.aiParticipantId").value((Object) null))
                .andExpect(jsonPath("$.profileImageUrl").value((Object) null))
                .andExpect(jsonPath("$.questionTargetAiParticipantId").value(AI_PARTICIPANT_ID))
                .andExpect(jsonPath("$.questionTargetName").value("소크라테스"))
                .andExpect(jsonPath("$.aiReplyStatus").value("PENDING"));

        verify(commentService, times(1)).createV2(MEMBER_ID, CLUB_ID, SENTENCE_ID,
                new CommentContent("왜일까요?"), AI_PARTICIPANT_ID);
        verify(analyticsTracker).track(MEMBER_ID,
                AnalyticsEvent.commentCreate(CLUB_ID, SENTENCE_ID, COMMENT_ID, AI_PARTICIPANT_ID));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"content\":\"감상을 남깁니다.\"}",
            "{\"content\":\"감상을 남깁니다.\",\"questionTargetAiParticipantId\":null}"
    })
    @DisplayName("질문 대상을 생략하거나 null로 보내면 일반 댓글을 생성한다")
    void createsOrdinaryCommentWithoutQuestionTarget(String requestBody) throws Exception {
        givenValidMember(MEMBER_ID);
        var createdAt = LocalDateTime.of(2026, 12, 2, 9, 0);
        var response = new CommentResponseV2(COMMENT_ID, MEMBER_ID, "독자", "감상을 남깁니다.", createdAt, null,
                true, 0, false);
        given(commentService.createV2(MEMBER_ID, CLUB_ID, SENTENCE_ID, new CommentContent("감상을 남깁니다."), null))
                .willReturn(response);

        mockMvc.perform(post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comments", CLUB_ID, SENTENCE_ID)
                        .header("X-Member-Id", Long.toString(MEMBER_ID))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.commentId").value(COMMENT_ID))
                .andExpect(jsonPath("$.memberId").value(MEMBER_ID))
                .andExpect(jsonPath("$.nickname").value("독자"))
                .andExpect(jsonPath("$.content").value("감상을 남깁니다."))
                .andExpect(jsonPath("$.createdAt").value("2026-12-02T09:00:00"))
                .andExpect(jsonPath("$.updatedAt").value((Object) null))
                .andExpect(jsonPath("$.mine").value(true))
                .andExpect(jsonPath("$.likeCount").value(0))
                .andExpect(jsonPath("$.likedByMe").value(false))
                .andExpect(jsonPath("$.writerType").value("MEMBER"))
                .andExpect(jsonPath("$.aiParticipantId").value((Object) null))
                .andExpect(jsonPath("$.profileImageUrl").value((Object) null))
                .andExpect(jsonPath("$.questionTargetAiParticipantId").value((Object) null))
                .andExpect(jsonPath("$.questionTargetName").value((Object) null))
                .andExpect(jsonPath("$.aiReplyStatus").value((Object) null));

        verify(commentService, times(1)).createV2(MEMBER_ID, CLUB_ID, SENTENCE_ID,
                new CommentContent("감상을 남깁니다."), null);
    }
    @Test
    @DisplayName("v2 댓글 목록에서 다른 회원의 질문 ID와 답변 대기 상태를 제공한다")
    void listsQuestionThatReaderCanWaitFor() throws Exception {
        givenValidMember(MEMBER_ID);
        var createdAt = LocalDateTime.of(2026, 12, 2, 9, 0);
        long writerId = MEMBER_ID + 1;
        var question = new CommentResponseV2(COMMENT_ID, writerId, "질문자", "왜일까요?", createdAt, null,
                false, 0, false, "MEMBER", null, null, AI_PARTICIPANT_ID, "소크라테스", AiReplyStatus.PENDING);
        given(commentService.findCommentsV2(MEMBER_ID, CLUB_ID, SENTENCE_ID))
                .willReturn(new CommentsResponseV2(List.of(question)));

        mockMvc.perform(post("/api/v2/clubs/{clubId}/sentences/{sentenceId}/comment-detail-views", CLUB_ID, SENTENCE_ID)
                        .header("X-Member-Id", Long.toString(MEMBER_ID)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.comments.length()").value(1))
                .andExpect(jsonPath("$.comments[0].commentId").value(COMMENT_ID))
                .andExpect(jsonPath("$.comments[0].memberId").value(writerId))
                .andExpect(jsonPath("$.comments[0].nickname").value("질문자"))
                .andExpect(jsonPath("$.comments[0].content").value("왜일까요?"))
                .andExpect(jsonPath("$.comments[0].createdAt").value("2026-12-02T09:00:00"))
                .andExpect(jsonPath("$.comments[0].updatedAt").value((Object) null))
                .andExpect(jsonPath("$.comments[0].mine").value(false))
                .andExpect(jsonPath("$.comments[0].likeCount").value(0))
                .andExpect(jsonPath("$.comments[0].likedByMe").value(false))
                .andExpect(jsonPath("$.comments[0].writerType").value("MEMBER"))
                .andExpect(jsonPath("$.comments[0].aiParticipantId").value((Object) null))
                .andExpect(jsonPath("$.comments[0].profileImageUrl").value((Object) null))
                .andExpect(jsonPath("$.comments[0].questionTargetAiParticipantId").value(AI_PARTICIPANT_ID))
                .andExpect(jsonPath("$.comments[0].questionTargetName").value("소크라테스"))
                .andExpect(jsonPath("$.comments[0].aiReplyStatus").value("PENDING"));

        verify(commentService, times(1)).findCommentsV2(MEMBER_ID, CLUB_ID, SENTENCE_ID);
    }
}
