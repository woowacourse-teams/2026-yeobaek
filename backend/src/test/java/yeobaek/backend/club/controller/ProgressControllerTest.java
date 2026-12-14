package yeobaek.backend.club.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.club.dto.PreciseProgressResponse;
import yeobaek.backend.club.dto.ProgressResponse;
import yeobaek.backend.club.service.ProgressService;
import yeobaek.backend.support.ControllerTest;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.NotFoundException;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

@WebMvcTest(ProgressController.class)
class ProgressControllerTest extends ControllerTest {

    @MockitoBean
    private ProgressService progressService;

    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    @Test
    @DisplayName("진도 갱신 요청을 서비스에 전달하고 전체 응답 계약을 반환한다")
    void updateProgress() throws Exception {
        givenValidMember(1L);
        var lastReadAt = LocalDateTime.of(2026, 8, 5, 14, 30);
        var response = new ProgressResponse(42, 13, lastReadAt);
        given(progressService.updateProgress(1L, 7L, 1042L)).willReturn(response);

        mockMvc.perform(put("/api/clubs/{clubId}/progress", 7L)
                        .header("X-Member-Id", "1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"passageId":1042}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.lastReadPassageSequence").value(42))
                .andExpect(jsonPath("$.progressRate").value(13))
                .andExpect(jsonPath("$.lastReadAt").value("2026-08-05T14:30:00"));

        verify(progressService, times(1)).updateProgress(1L, 7L, 1042L);
        verify(analyticsTracker).track(1L, AnalyticsEvent.progressUpdate(7L, 1042L, 42, 13));
    }

    @Test
    @DisplayName("진도 갱신 본문이 없으면 서비스를 호출하지 않는다")
    void rejectMissingUpdateBody() throws Exception {
        givenValidMember(4L);

        mockMvc.perform(put("/api/clubs/{clubId}/progress", 7L)
                        .header("X-Member-Id", "4")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(result -> assertInstanceOf(
                        HttpMessageNotReadableException.class,
                        result.getResolvedException()));

        verifyNoInteractions(progressService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"passageId\":null}"})
    @DisplayName("필수 본문 ID가 누락되거나 null이면 진도 서비스를 호출하지 않는다")
    void rejectMissingOrNullPassageId(String content) throws Exception {
        givenValidMember(4L);

        mockMvc.perform(put("/api/clubs/{clubId}/progress", 7L)
                        .header("X-Member-Id", "4")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(content))
                .andExpect(status().isBadRequest())
                .andExpect(result -> assertInstanceOf(MethodArgumentNotValidException.class, result.getResolvedException()));

        verifyNoInteractions(progressService);
    }

    @Test
    @DisplayName("서비스 예외를 변경하지 않고 전파한다")
    void propagateServiceException() throws Exception {
        givenValidMember(5L);
        var serviceException = new NotFoundException(
                ErrorCode.PASSAGE_NOT_FOUND,
                "진도를 갱신할 본문이 존재하지 않습니다: passageId=999");
        given(progressService.updateProgress(5L, 7L, 999L)).willThrow(serviceException);

        var result = mockMvc.perform(put("/api/clubs/{clubId}/progress", 7L)
                        .header("X-Member-Id", "5")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"passageId":999}
                                """))
                .andReturn();

        assertSame(serviceException, result.getResolvedException(),
                "컨트롤러는 서비스 예외 인스턴스를 변경하지 않아야 한다");
        verify(progressService, times(1)).updateProgress(5L, 7L, 999L);
    }

    @Nested
    @DisplayName("모임 진도 저장 v2")
    class PreciseProgressUpdate {

        @Test
        @DisplayName("정밀 위치를 전달하면 서비스에 전달하고 저장한 위치 세 필드만 반환한다")
        void updatePreciseProgress() throws Exception {
            givenValidMember(1L);
            int characterOffset = 7;
            var response = new PreciseProgressResponse(1042L, 5012L, characterOffset);
            given(progressService.updateProgress(1L, 7L, 1042L, 5012L, characterOffset)).willReturn(response);

            mockMvc.perform(put("/api/v2/clubs/{clubId}/progress", 7L)
                            .header("X-Member-Id", "1")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("""
                                    {"passageId":1042,"sentenceId":5012,"characterOffset":7}
                                    """))
                    .andExpect(status().isOk())
                    .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                    .andExpect(jsonPath("$.*", hasSize(3)))
                    .andExpect(jsonPath("$.lastReadPassageId").value(1042))
                    .andExpect(jsonPath("$.lastReadSentenceId").value(5012))
                    .andExpect(jsonPath("$.lastReadCharacterOffset").value(characterOffset));

            verify(progressService, times(1)).updateProgress(1L, 7L, 1042L, 5012L, characterOffset);
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{\"sentenceId\":5012,\"characterOffset\":7}",
                "{\"passageId\":1042,\"characterOffset\":7}",
                "{\"passageId\":1042,\"sentenceId\":5012}",
                "{\"passageId\":null,\"sentenceId\":5012,\"characterOffset\":7}",
                "{\"passageId\":1042,\"sentenceId\":null,\"characterOffset\":7}",
                "{\"passageId\":1042,\"sentenceId\":5012,\"characterOffset\":null}"
        })
        @DisplayName("필수 위치 값이 누락되거나 null이면 진도 저장을 거절한다")
        void rejectMissingOrNullPositionFields(String requestBody) throws Exception {
            givenValidMember(4L);

            mockMvc.perform(put("/api/v2/clubs/{clubId}/progress", 7L)
                            .header("X-Member-Id", "4")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(requestBody))
                    .andExpect(status().isBadRequest())
                    .andExpect(result -> assertInstanceOf(
                            MethodArgumentNotValidException.class, result.getResolvedException()));

            verifyNoInteractions(progressService);
        }
    }
}
