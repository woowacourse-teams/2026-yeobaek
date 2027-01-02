package yeobaek.backend.admin.dto;

import yeobaek.backend.ai.domain.AiPersona;

public record AdminAiPersonaResponse(
        Long personaId, String name, String profileImageKey, String profileImageUrl, String instructions,
        boolean deletable, String deletionBlockedReason
) {
    public static AdminAiPersonaResponse of(AiPersona persona, String imageUrl, boolean deletable,
                                            String deletionBlockedReason) {
        return new AdminAiPersonaResponse(persona.getId(), persona.getName(), persona.getProfileImageKey(),
                imageUrl, persona.getInstructions(), deletable, deletionBlockedReason);
    }
}
