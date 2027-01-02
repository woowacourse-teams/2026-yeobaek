package yeobaek.backend.admin.controller;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.admin.dto.AdminAiPersonaUpdateRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadRequest;
import yeobaek.backend.admin.dto.AiPersonaImageUploadResponse;
import yeobaek.backend.admin.service.AdminAiPersonaService;
import yeobaek.backend.admin.service.AdminImageUploadService;

@Tag(name = "관리자")
@SecurityRequirement(name = "adminToken")
@RestController
@RequiredArgsConstructor
@Slf4j
public class AdminAiPersonaController {

    private static final String PERSONA_ID = "personaId";

    private final AdminAiPersonaService personaService;
    private final AdminImageUploadService imageUploadService;

    @Operation(summary = "AI 페르소나 관리 목록 조회", description = "이름, 프로필 이미지와 지침을 편집할 수 있는 전체 목록을 반환한다.")
    @GetMapping("/api/admin/ai-personas")
    public List<AdminAiPersonaResponse> findAll() {
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.findAll")
                .log("관리자 AI 페르소나 목록 API 처리를 시작합니다.");
        List<AdminAiPersonaResponse> response = personaService.findAll();
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.findAll").addKeyValue(RESULT, SUCCESS)
                .addKeyValue("resultCount", response.size()).log("관리자 AI 페르소나 목록 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 페르소나 추가", description = "이름, 프로필 이미지 UUID, 지침으로 페르소나를 등록한다.")
    @PostMapping("/api/admin/ai-personas")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminAiPersonaResponse create(@Valid @RequestBody AdminAiPersonaCreateRequest request) {
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.create")
                .log("관리자 AI 페르소나 등록 API 처리를 시작합니다.");
        AdminAiPersonaResponse response = personaService.create(request);
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.create").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(PERSONA_ID, response.personaId()).log("관리자 AI 페르소나 등록 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 페르소나 수정", description = "요청에 지정한 필드를 수정한다. 생략하거나 null인 필드는 유지한다.")
    @PatchMapping("/api/admin/ai-personas/{personaId}")
    public AdminAiPersonaResponse update(@PathVariable Long personaId,
                                        @Valid @RequestBody AdminAiPersonaUpdateRequest request) {
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.update").addKeyValue(PERSONA_ID, personaId)
                .addKeyValue("nameProvided", request.name() != null)
                .addKeyValue("profileImageProvided", request.profileImageKey() != null)
                .addKeyValue("instructionsProvided", request.instructions() != null)
                .log("관리자 AI 페르소나 수정 API 처리를 시작합니다.");
        AdminAiPersonaResponse response = personaService.update(personaId, request);
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.update").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(PERSONA_ID, personaId).log("관리자 AI 페르소나 수정 API 처리를 완료했습니다.");
        return response;
    }

    @Operation(summary = "AI 페르소나 삭제", description = "모임에 초대된 적 없는 페르소나만 영구 삭제한다. 프로필 이미지 객체는 유지한다.")
    @DeleteMapping("/api/admin/ai-personas/{personaId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long personaId) {
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.delete").addKeyValue(PERSONA_ID, personaId)
                .log("관리자 AI 페르소나 삭제를 시작합니다.");
        personaService.delete(personaId);
        log.atInfo().addKeyValue(OPERATION, "admin.aiPersona.delete").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(PERSONA_ID, personaId).log("관리자 AI 페르소나 삭제를 완료했습니다.");
    }

    @Operation(summary = "AI 프로필 이미지 업로드 URL 발급",
            description = "JPEG·PNG·WebP 파일의 메타데이터를 받는다. 1바이트 이상 5 MiB 이하이며 URL은 10분간 유효하다. "
                    + "uploadUrl에 파일 바이트를 PUT할 때 requiredHeaders를 함께 보낸다. "
                    + "응답에는 AI 프로필 이미지 UUID도 포함된다.")
    @PostMapping("/api/admin/ai-persona-images/upload-url")
    public AiPersonaImageUploadResponse issueUploadUrl(@Valid @RequestBody AiPersonaImageUploadRequest request) {
        return imageUploadService.issueAiPersonaUploadUrl(request);
    }
}
