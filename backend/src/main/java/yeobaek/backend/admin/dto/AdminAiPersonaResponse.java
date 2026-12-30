package yeobaek.backend.admin.dto;

import yeobaek.backend.ai.domain.AiPersona;

public record AdminAiPersonaResponse(
        Long personaId, String name, String profileImageKey, String profileImageUrl, String instructions,
        boolean deletable, String deletionBlockedReason
) {
    public static final String DELETION_BLOCKED_REASON = "모임에 초대된 적 있는 페르소나는 삭제할 수 없습니다.";

    public static AdminAiPersonaResponse of(AiPersona persona, String imageUrl, boolean deletable) {
        return new AdminAiPersonaResponse(persona.getId(), persona.getName(), persona.getProfileImageKey(),
                imageUrl, persona.getInstructions(), deletable, deletable ? null : DELETION_BLOCKED_REASON);
    }
}
