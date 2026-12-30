package yeobaek.backend.admin.service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.admin.dto.AdminAiPersonaCreateRequest;
import yeobaek.backend.admin.dto.AdminAiPersonaResponse;
import yeobaek.backend.admin.dto.AdminAiPersonaUpdateRequest;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.InvalidRequestException;
import yeobaek.backend.support.NotFoundException;

@Service
@RequiredArgsConstructor
public class AdminAiPersonaService {

    private static final String DELETION_BLOCKED_REASON = "모임에 초대된 적 있는 페르소나는 삭제할 수 없습니다.";

    private final AiPersonaRepository personaRepository;
    private final AiProfileImageUrlResolver imageUrlResolver;
    private final AiParticipantRepository participantRepository;

    @Transactional(readOnly = true)
    public List<AdminAiPersonaResponse> findAll() {
        var invitedPersonaIds = new HashSet<>(participantRepository.findInvitedPersonaIds());
        return personaRepository.findAll(Sort.by("id")).stream()
                .map(persona -> response(persona, !invitedPersonaIds.contains(persona.getId()))).toList();
    }

    @Transactional
    public AdminAiPersonaResponse create(AdminAiPersonaCreateRequest request) {
        AiPersona persona = personaRepository.save(
                new AiPersona(request.name(), request.profileImageKey(), request.instructions()));
        return response(persona, true);
    }

    @Transactional
    public AdminAiPersonaResponse update(Long personaId, AdminAiPersonaUpdateRequest request) {
        AiPersona persona = personaRepository.findById(personaId)
                .orElseThrow(() -> new InvalidRequestException("AI 페르소나를 찾을 수 없습니다.",
                        Map.of("personaId", String.valueOf(personaId))));

        persona.update(request.name(), request.profileImageKey(), request.instructions());
        return response(persona, !participantRepository.existsByPersonaId(personaId));
    }

    @Transactional
    public void delete(Long personaId) {
        if (!personaRepository.existsById(personaId)) {
            throw new NotFoundException(ErrorCode.AI_PERSONA_NOT_FOUND, "페르소나가 존재하지 않습니다.");
        }
        try {
            if (personaRepository.deleteIfNeverInvited(personaId) == 0) {
                throw new BadRequestException(ErrorCode.AI_PERSONA_IN_USE,
                        DELETION_BLOCKED_REASON);
            }
        } catch (DataIntegrityViolationException exception) {
            // 사전 조회 이후 초대가 커밋된 경우에도 FK를 해제하지 않고 정책 오류로 응답한다.
            Throwable cause = exception;
            while (cause != null) {
                if (cause instanceof ConstraintViolationException violation) {
                    String constraintName = violation.getConstraintName();
                    if ("fk_ai_participants_persona".equals(constraintName)
                            || "ai_participants.fk_ai_participants_persona".equals(constraintName)) {
                        throw new BadRequestException(ErrorCode.AI_PERSONA_IN_USE,
                                DELETION_BLOCKED_REASON, exception,
                                Map.of("personaId", String.valueOf(personaId)));
                    }
                }
                cause = cause.getCause();
            }
            throw exception;
        }
    }

    private AdminAiPersonaResponse response(AiPersona persona, boolean deletable) {
        String deletionBlockedReason = deletable ? null : DELETION_BLOCKED_REASON;
        return AdminAiPersonaResponse.of(persona, imageUrlResolver.resolve(persona.getProfileImageKey()), deletable,
                deletionBlockedReason);
    }
}
