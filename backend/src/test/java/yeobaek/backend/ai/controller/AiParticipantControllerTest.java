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

    @MockitoBean
    private AiParticipantService participantService;

    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @Test
    @DisplayName("초대 가능한 페르소나의 ID, 이름과 이미지 URL을 반환한다")
    void findInvitable() throws Exception {
        givenValidMember(1L);
        given(participantService.findInvitable(1L, 2L))
                .willReturn(List.of(new AiPersonaResponse(3L, "소크라테스", "https://images.test/profile")));

        mockMvc.perform(get("/api/clubs/2/ai-personas/invitable").header("X-Member-Id", 1))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].personaId").value(3))
                .andExpect(jsonPath("$[0].name").value("소크라테스"))
                .andExpect(jsonPath("$[0].profileImageUrl").value("https://images.test/profile"));

        verify(participantService, times(1)).findInvitable(1L, 2L);
        verify(analyticsTracker).track(1L, AnalyticsEvent.aiPersonasView(2L, 1));
    }

    @Test
    @DisplayName("선택한 페르소나로 초대 요청을 전달하고 생성된 AI 참여자를 반환한다")
    void invite() throws Exception {
        givenValidMember(1L);
        given(participantService.invite(1L, 2L, 3L))
                .willReturn(new AiParticipantResponse(4L, 3L, "소크라테스", "https://images.test/profile"));

        mockMvc.perform(post("/api/clubs/2/ai-participants").header("X-Member-Id", 1)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"personaId\":3}"))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.aiParticipantId").value(4))
                .andExpect(jsonPath("$.personaId").value(3))
                .andExpect(jsonPath("$.name").value("소크라테스"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://images.test/profile"));

        verify(participantService, times(1)).invite(1L, 2L, 3L);
        verify(analyticsTracker).track(1L, AnalyticsEvent.aiParticipantInvite(2L, 3L, 4L));
    }

    @Test
    @DisplayName("질문할 수 있는 AI 참여자의 ID와 페르소나 정보를 반환한다")
    void findParticipants() throws Exception {
        givenValidMember(1L);
        given(participantService.findParticipants(1L, 2L))
                .willReturn(List.of(new AiParticipantResponse(4L, 3L, "소크라테스", "https://images.test/profile")));

        mockMvc.perform(get("/api/clubs/2/ai-participants").header("X-Member-Id", 1))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].aiParticipantId").value(4))
                .andExpect(jsonPath("$[0].personaId").value(3))
                .andExpect(jsonPath("$[0].name").value("소크라테스"))
                .andExpect(jsonPath("$[0].profileImageUrl").value("https://images.test/profile"));

        verify(participantService, times(1)).findParticipants(1L, 2L);
        verify(analyticsTracker).track(1L, AnalyticsEvent.aiParticipantsView(2L, 1));
    }

    @Test
    @DisplayName("질문 가능한 AI가 없으면 빈 배열을 반환한다")
    void findEmptyActiveParticipants() throws Exception {
        givenValidMember(1L);
        given(participantService.findParticipants(1L, 2L)).willReturn(List.of());

        mockMvc.perform(get("/api/clubs/2/ai-participants").header("X-Member-Id", 1))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(0));

        verify(participantService, times(1)).findParticipants(1L, 2L);
        verify(analyticsTracker).track(1L, AnalyticsEvent.aiParticipantsView(2L, 0));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("추방 요청의 댓글 삭제 선택을 전달하고 빈 204 응답을 반환한다")
    void expel(boolean deleteComments) throws Exception {
        givenValidMember(1L);

        mockMvc.perform(delete("/api/clubs/2/ai-participants/4").header("X-Member-Id", 1)
                        .param("deleteComments", Boolean.toString(deleteComments)))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        verify(participantService, times(1)).expel(1L, 2L, 4L, deleteComments);
        verify(analyticsTracker).track(1L, AnalyticsEvent.aiParticipantExpel(2L, 4L, deleteComments));
    }

    @Test
    @DisplayName("초대할 페르소나 ID가 없으면 요청을 거절한다")
    void rejectMissingPersona() throws Exception {
        givenValidMember(1L);

        mockMvc.perform(post("/api/clubs/2/ai-participants").header("X-Member-Id", 1)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(participantService, analyticsTracker);
    }

    @Test
    @DisplayName("추방 시 댓글 삭제 선택이 없으면 요청을 거절한다")
    void rejectMissingDeleteCommentsChoice() throws Exception {
        givenValidMember(1L);

        mockMvc.perform(delete("/api/clubs/2/ai-participants/4").header("X-Member-Id", 1))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(participantService, analyticsTracker);
    }

    @Test
    @DisplayName("서비스의 대표 오류를 그대로 전달한다")
    void propagateServiceException() throws Exception {
        givenValidMember(1L);
        var exception = new BadRequestException(ErrorCode.NOT_CLUB_MEMBER, "모임에 참여해야 합니다.");
        given(participantService.findParticipants(1L, 2L)).willThrow(exception);

        MvcResult result = mockMvc.perform(get("/api/clubs/2/ai-participants").header("X-Member-Id", 1))
                .andExpect(status().isBadRequest())
                .andReturn();

        assertSame(exception, result.getResolvedException(), "서비스 예외가 그대로 전파되어야 합니다.");
        verify(participantService, times(1)).findParticipants(1L, 2L);
        verifyNoInteractions(analyticsTracker);
    }
}
