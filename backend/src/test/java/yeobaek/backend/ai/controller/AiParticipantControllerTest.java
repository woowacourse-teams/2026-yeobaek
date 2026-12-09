package yeobaek.backend.ai.controller;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import yeobaek.backend.ai.dto.AiParticipantResponse;
import yeobaek.backend.ai.dto.AiPersonaResponse;
import yeobaek.backend.ai.service.AiParticipantService;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ControllerTest;
import yeobaek.backend.support.ErrorCode;

@WebMvcTest(AiParticipantController.class)
class AiParticipantControllerTest extends ControllerTest {

    private static final long MEMBER_ID = 1L;
    private static final long CLUB_ID = 2L;
    private static final long PERSONA_ID = 3L;
    private static final long AI_PARTICIPANT_ID = 4L;

    @MockitoBean
    private AiParticipantService participantService;

    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @Test
    @DisplayName("초대 가능한 페르소나의 ID, 이름과 이미지 URL을 반환한다")
    void findInvitable() throws Exception {
        givenValidMember(MEMBER_ID);
        given(participantService.findInvitable(MEMBER_ID, CLUB_ID))
                .willReturn(List.of(new AiPersonaResponse(PERSONA_ID, "소크라테스", "https://images.test/profile")));

        mockMvc.perform(get("/api/clubs/{clubId}/ai-personas/invitable", CLUB_ID).header("X-Member-Id", MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$[0].name").value("소크라테스"))
                .andExpect(jsonPath("$[0].profileImageUrl").value("https://images.test/profile"));

        verify(participantService, times(1)).findInvitable(MEMBER_ID, CLUB_ID);
        verify(analyticsTracker).track(MEMBER_ID, AnalyticsEvent.aiPersonasView(CLUB_ID, 1));
    }

    @Test
    @DisplayName("선택한 페르소나로 초대 요청을 전달하고 생성된 AI 참여자를 반환한다")
    void invite() throws Exception {
        givenValidMember(MEMBER_ID);
        given(participantService.invite(MEMBER_ID, CLUB_ID, PERSONA_ID))
                .willReturn(new AiParticipantResponse(AI_PARTICIPANT_ID, PERSONA_ID,
                        "소크라테스", "https://images.test/profile"));

        mockMvc.perform(post("/api/clubs/{clubId}/ai-participants", CLUB_ID).header("X-Member-Id", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"personaId\":%d}".formatted(PERSONA_ID)))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.aiParticipantId").value((int) AI_PARTICIPANT_ID))
                .andExpect(jsonPath("$.personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$.name").value("소크라테스"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://images.test/profile"));

        verify(participantService, times(1)).invite(MEMBER_ID, CLUB_ID, PERSONA_ID);
        verify(analyticsTracker).track(MEMBER_ID,
                AnalyticsEvent.aiParticipantInvite(CLUB_ID, PERSONA_ID, AI_PARTICIPANT_ID));
    }

    @Test
    @DisplayName("질문할 수 있는 AI 참여자의 ID와 페르소나 정보를 반환한다")
    void findParticipants() throws Exception {
        givenValidMember(MEMBER_ID);
        given(participantService.findParticipants(MEMBER_ID, CLUB_ID))
                .willReturn(List.of(new AiParticipantResponse(AI_PARTICIPANT_ID, PERSONA_ID,
                        "소크라테스", "https://images.test/profile")));

        mockMvc.perform(get("/api/clubs/{clubId}/ai-participants", CLUB_ID).header("X-Member-Id", MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].aiParticipantId").value((int) AI_PARTICIPANT_ID))
                .andExpect(jsonPath("$[0].personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$[0].name").value("소크라테스"))
                .andExpect(jsonPath("$[0].profileImageUrl").value("https://images.test/profile"));

        verify(participantService, times(1)).findParticipants(MEMBER_ID, CLUB_ID);
        verify(analyticsTracker).track(MEMBER_ID, AnalyticsEvent.aiParticipantsView(CLUB_ID, 1));
    }

    @Test
    @DisplayName("질문 가능한 AI가 없으면 빈 배열을 반환한다")
    void findEmptyActiveParticipants() throws Exception {
        givenValidMember(MEMBER_ID);
        given(participantService.findParticipants(MEMBER_ID, CLUB_ID)).willReturn(List.of());

        mockMvc.perform(get("/api/clubs/{clubId}/ai-participants", CLUB_ID).header("X-Member-Id", MEMBER_ID))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(0));

        verify(participantService, times(1)).findParticipants(MEMBER_ID, CLUB_ID);
        verify(analyticsTracker).track(MEMBER_ID, AnalyticsEvent.aiParticipantsView(CLUB_ID, 0));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("추방 요청의 댓글 삭제 선택을 전달하고 빈 204 응답을 반환한다")
    void expel(boolean deleteComments) throws Exception {
        givenValidMember(MEMBER_ID);

        mockMvc.perform(delete("/api/clubs/{clubId}/ai-participants/{aiParticipantId}",
                        CLUB_ID, AI_PARTICIPANT_ID).header("X-Member-Id", MEMBER_ID)
                        .param("deleteComments", Boolean.toString(deleteComments)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(participantService, times(1)).expel(MEMBER_ID, CLUB_ID, AI_PARTICIPANT_ID, deleteComments);
        verify(analyticsTracker).track(MEMBER_ID,
                AnalyticsEvent.aiParticipantExpel(CLUB_ID, AI_PARTICIPANT_ID, deleteComments));
    }

    @Test
    @DisplayName("초대할 페르소나 ID가 없으면 요청을 거절한다")
    void rejectMissingPersona() throws Exception {
        givenValidMember(MEMBER_ID);

        mockMvc.perform(post("/api/clubs/{clubId}/ai-participants", CLUB_ID).header("X-Member-Id", MEMBER_ID)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(participantService, analyticsTracker);
    }

    @Test
    @DisplayName("추방 시 댓글 삭제 선택이 없으면 요청을 거절한다")
    void rejectMissingDeleteCommentsChoice() throws Exception {
        givenValidMember(MEMBER_ID);

        mockMvc.perform(delete("/api/clubs/{clubId}/ai-participants/{aiParticipantId}",
                        CLUB_ID, AI_PARTICIPANT_ID).header("X-Member-Id", MEMBER_ID))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(participantService, analyticsTracker);
    }

    @Test
    @DisplayName("서비스의 대표 오류를 그대로 전달한다")
    void propagateServiceException() throws Exception {
        givenValidMember(MEMBER_ID);
        var exception = new BadRequestException(ErrorCode.NOT_CLUB_MEMBER, "모임에 참여해야 합니다.");
        given(participantService.findParticipants(MEMBER_ID, CLUB_ID)).willThrow(exception);

        MvcResult result = mockMvc.perform(get("/api/clubs/{clubId}/ai-participants", CLUB_ID).header("X-Member-Id", MEMBER_ID))
                .andExpect(status().isBadRequest())
                .andReturn();

        assertSame(exception, result.getResolvedException(), "서비스 예외가 그대로 전파되어야 합니다.");
        verify(participantService, times(1)).findParticipants(MEMBER_ID, CLUB_ID);
        verifyNoInteractions(analyticsTracker);
    }
}
