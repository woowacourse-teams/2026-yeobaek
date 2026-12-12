package yeobaek.backend.admin.service;

import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.admin.dto.AdminAiPersonaUpdateRequest;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.support.InvalidRequestException;
import yeobaek.backend.support.storage.S3StorageProperties;

@Service
@RequiredArgsConstructor
public class AdminAiPersonaService {

    private final AiPersonaRepository personaRepository;
    private final AiProfileImageUrlResolver imageUrlResolver;
    private final S3StorageProperties storageProperties;

    @Transactional(readOnly = true)
    public List<AdminAiPersonaResponse> findAll() {
        return personaRepository.findAll(Sort.by("id")).stream().map(this::response).toList();
    }

    @Transactional
    public AdminAiPersonaResponse create(AdminAiPersonaCreateRequest request) {
        validateImageKey(request.profileImageKey());

        AiPersona persona = personaRepository.save(
                new AiPersona(request.name(), request.profileImageKey(), request.instructions()));
        return response(persona);
    }

    @Transactional
    public AdminAiPersonaResponse update(Long personaId, AdminAiPersonaUpdateRequest request) {
        AiPersona persona = personaRepository.findById(personaId)
                .orElseThrow(() -> new InvalidRequestException("AI 페르소나를 찾을 수 없습니다.",
                        Map.of("personaId", String.valueOf(personaId))));

        if (request.profileImageKey() != null) {
            validateImageKey(request.profileImageKey());
        }

        persona.update(request.name(), request.profileImageKey(), request.instructions());
        return response(persona);
    }

    private AdminAiPersonaResponse response(AiPersona persona) {
        return AdminAiPersonaResponse.of(persona, imageUrlResolver.resolve(persona.getProfileImageKey()));
    }

    private void validateImageKey(String key) {
        String prefix = storageProperties.prefix() + AdminImageUploadService.AI_PERSONA_IMAGE_KEY_PATH;

        if (key == null || !key.startsWith(prefix)
                || !key.substring(prefix.length()).matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")) {
            throw new InvalidRequestException("발급받은 AI 프로필 이미지 키를 사용해야 합니다.",
                    Map.of("reason", "invalid_ai_profile_image_key"));
        }
    }
}
