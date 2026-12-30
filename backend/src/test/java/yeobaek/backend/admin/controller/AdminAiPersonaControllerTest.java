package yeobaek.backend.admin.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.admin.dto.AdminAiPersonaUpdateRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadResponse;
import yeobaek.backend.admin.service.AdminAiPersonaService;
import yeobaek.backend.admin.service.AdminImageUploadService;
import yeobaek.backend.support.ControllerTest;

@WebMvcTest(AdminAiPersonaController.class)
@TestPropertySource(properties = "admin.token=controller-test-token")
class AdminAiPersonaControllerTest extends ControllerTest {

    private static final long PERSONA_ID = 7L;
    private static final long PROFILE_IMAGE_BYTES = 120L;

    @MockitoBean
    private AdminAiPersonaService personaService;

    @MockitoBean
    private AdminImageUploadService imageUploadService;

    @Test
    @DisplayName("페르소나 등록 요청을 전달하고 생성된 편집 정보를 반환한다")
    void createPersona() throws Exception {
        var request = new AdminAiPersonaCreateRequest("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "질문한다");
        given(personaService.create(request)).willReturn(persona());

        mockMvc.perform(post("/api/admin/ai-personas").header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"소크라테스","profileImageKey":"123e4567-e89b-12d3-a456-426614174000","instructions":"질문한다"}
                                """))
                .andExpect(status().isCreated())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$.name").value("소크라테스"))
                .andExpect(jsonPath("$.profileImageKey").value("123e4567-e89b-12d3-a456-426614174000"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://images.example/profile"))
                .andExpect(jsonPath("$.instructions").value("질문한다"))
                .andExpect(jsonPath("$.deletable").value(true))
                .andExpect(jsonPath("$.deletionBlockedReason").value(org.hamcrest.Matchers.nullValue()));

        verify(personaService, times(1)).create(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"name\":\"소크라테스\",\"instructions\":\"질문한다\"}",
            "{\"name\":\"소크라테스\",\"profileImageKey\":null,\"instructions\":\"질문한다\"}"
    })
    @DisplayName("수정 요청에서 생략하거나 null인 이미지 키는 null로 전달한다")
    void bindUnspecifiedImageOnUpdate(String body) throws Exception {
        var request = new AdminAiPersonaUpdateRequest("소크라테스", null, "질문한다");
        given(personaService.update(PERSONA_ID, request)).willReturn(persona());

        mockMvc.perform(patch("/api/admin/ai-personas/{personaId}", PERSONA_ID).header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$.name").value("소크라테스"))
                .andExpect(jsonPath("$.profileImageKey").value("123e4567-e89b-12d3-a456-426614174000"))
                .andExpect(jsonPath("$.profileImageUrl").value("https://images.example/profile"))
                .andExpect(jsonPath("$.instructions").value("질문한다"))
                .andExpect(jsonPath("$.deletable").value(true))
                .andExpect(jsonPath("$.deletionBlockedReason").value(org.hamcrest.Matchers.nullValue()));

        verify(personaService, times(1)).update(PERSONA_ID, request);
    }

    @Test
    @DisplayName("이미지 교체를 포함한 수정 요청의 모든 필드를 전달한다")
    void bindReplacementImageOnUpdate() throws Exception {
        var request = new AdminAiPersonaUpdateRequest("독서 친구", "123e4567-e89b-12d3-a456-426614174001",
                "친절하게 답한다");
        var response = new AdminAiPersonaResponse(PERSONA_ID, request.name(), request.profileImageKey(),
                "https://images.example/replacement", request.instructions(), true, null);
        given(personaService.update(PERSONA_ID, request)).willReturn(response);

        mockMvc.perform(patch("/api/admin/ai-personas/{personaId}", PERSONA_ID)
                        .header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"name":"독서 친구","profileImageKey":"123e4567-e89b-12d3-a456-426614174001","instructions":"친절하게 답한다"}
                                """))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$.name").value(request.name()))
                .andExpect(jsonPath("$.profileImageKey").value(request.profileImageKey()))
                .andExpect(jsonPath("$.profileImageUrl").value(response.profileImageUrl()))
                .andExpect(jsonPath("$.instructions").value(request.instructions()))
                .andExpect(jsonPath("$.deletable").value(true))
                .andExpect(jsonPath("$.deletionBlockedReason").value(org.hamcrest.Matchers.nullValue()));

        verify(personaService, times(1)).update(PERSONA_ID, request);
    }
    @Test
    @DisplayName("편집 가능한 페르소나 목록의 모든 응답 필드를 반환한다")
    void listPersonasForEditing() throws Exception {
        given(personaService.findAll()).willReturn(List.of(persona()));

        mockMvc.perform(get("/api/admin/ai-personas").header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].personaId").value((int) PERSONA_ID))
                .andExpect(jsonPath("$[0].name").value("소크라테스"))
                .andExpect(jsonPath("$[0].profileImageKey").value("123e4567-e89b-12d3-a456-426614174000"))
                .andExpect(jsonPath("$[0].profileImageUrl").value("https://images.example/profile"))
                .andExpect(jsonPath("$[0].instructions").value("질문한다"))
                .andExpect(jsonPath("$[0].deletable").value(true))
                .andExpect(jsonPath("$[0].deletionBlockedReason").value(org.hamcrest.Matchers.nullValue()));

        verify(personaService, times(1)).findAll();
    }

    @Test
    @DisplayName("등록한 페르소나가 없으면 빈 목록을 반환한다")
    void listNoPersonas() throws Exception {
        given(personaService.findAll()).willReturn(List.of());

        mockMvc.perform(get("/api/admin/ai-personas").header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$").isArray())
                .andExpect(jsonPath("$").isEmpty());

        verify(personaService, times(1)).findAll();
    }
    @Test
    @DisplayName("파일 메타데이터를 전달하고 업로드 URL과 필수 헤더를 반환한다")
    void issueImageUploadUrl() throws Exception {
        var request = new AiPersonaImageUploadRequest("image/png", PROFILE_IMAGE_BYTES);
        var response = new AiPersonaImageUploadResponse("123e4567-e89b-12d3-a456-426614174000", "https://s3.example/upload",
                Instant.parse("2026-12-02T01:00:00Z"), Map.of("Content-Type", "image/png"));
        given(imageUploadService.issueAiPersonaUploadUrl(request)).willReturn(response);

        mockMvc.perform(post("/api/admin/ai-persona-images/upload-url")
                        .header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"contentType\":\"image/png\",\"contentLength\":%d}"
                                .formatted(PROFILE_IMAGE_BYTES)))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.profileImageKey").value(response.profileImageKey()))
                .andExpect(jsonPath("$.uploadUrl").value(response.uploadUrl()))
                .andExpect(jsonPath("$.expiresAt").value("2026-12-02T01:00:00Z"))
                .andExpect(jsonPath("$.requiredHeaders['Content-Type']").value("image/png"));

        verify(imageUploadService, times(1)).issueAiPersonaUploadUrl(request);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"profileImageKey\":\"123e4567-e89b-12d3-a456-426614174000\",\"instructions\":\"질문한다\"}",
            "{\"name\":\"소크라테스\",\"instructions\":\"질문한다\"}",
            "{\"name\":\"소크라테스\",\"profileImageKey\":\"123e4567-e89b-12d3-a456-426614174000\"}",
            "{\"name\":\"   \",\"profileImageKey\":\"123e4567-e89b-12d3-a456-426614174000\",\"instructions\":\"질문한다\"}"
    })
    @DisplayName("페르소나 등록의 필수값이 없거나 이름이 공백뿐이면 요청을 거절한다")
    void rejectMissingCreateFields(String body) throws Exception {
        mockMvc.perform(post("/api/admin/ai-personas").header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(personaService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"contentType\":\"image/png\"}", "{\"contentLength\":120}"})
    @DisplayName("업로드 이미지의 형식이나 크기가 없으면 요청을 거절한다")
    void rejectMissingImageMetadata(String body) throws Exception {
        mockMvc.perform(post("/api/admin/ai-persona-images/upload-url")
                        .header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(imageUploadService);
    }

    @Test
    @DisplayName("서비스의 대표 오류를 그대로 전달한다")
    void propagateServiceException() throws Exception {
        var request = new AdminAiPersonaUpdateRequest(null, null, "질문한다");
        var failure = new IllegalArgumentException("페르소나 없음");
        given(personaService.update(PERSONA_ID, request)).willThrow(failure);

        mockMvc.perform(patch("/api/admin/ai-personas/{personaId}", PERSONA_ID).header("X-Admin-Token", "controller-test-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"instructions\":\"질문한다\"}"))
                .andExpect(result -> assertThat(result.getResolvedException()).isSameAs(failure));

        verify(personaService, times(1)).update(PERSONA_ID, request);
    }

    @Test
    @DisplayName("페르소나 삭제 요청을 전달하고 빈 204 응답을 반환한다")
    void deletePersona() throws Exception {
        mockMvc.perform(delete("/api/admin/ai-personas/{personaId}", PERSONA_ID)
                        .header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        verify(personaService, times(1)).delete(PERSONA_ID);
    }

    @Test
    @DisplayName("삭제 불가 사유를 목록에 반환한다")
    void listBlockedPersona() throws Exception {
        given(personaService.findAll()).willReturn(List.of(new AdminAiPersonaResponse(PERSONA_ID,
                "소크라테스", "123e4567-e89b-12d3-a456-426614174000", "https://images.example/profile", "질문한다",
                false, AdminAiPersonaResponse.DELETION_BLOCKED_REASON)));
        mockMvc.perform(get("/api/admin/ai-personas").header("X-Admin-Token", "controller-test-token"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].deletable").value(false))
                .andExpect(jsonPath("$[0].deletionBlockedReason").value(AdminAiPersonaResponse.DELETION_BLOCKED_REASON));
        verify(personaService, times(1)).findAll();
    }

    private AdminAiPersonaResponse persona() {
        return new AdminAiPersonaResponse(PERSONA_ID, "소크라테스", "123e4567-e89b-12d3-a456-426614174000",
                "https://images.example/profile", "질문한다", true, null);
    }
}
