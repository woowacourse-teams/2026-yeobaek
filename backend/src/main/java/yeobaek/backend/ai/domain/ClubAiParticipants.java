package yeobaek.backend.ai.domain;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import yeobaek.backend.club.domain.Club;

public final class ClubAiParticipants {

    private final Set<Long> participatingPersonaIds;

    public ClubAiParticipants(Club club, List<AiParticipant> participants) {
        this.participatingPersonaIds = participants.stream()
                .filter(participant -> participant.participatesIn(club.getId()))
                .map(participant -> participant.getPersona().getId())
                .collect(Collectors.toUnmodifiableSet());
    }

    public boolean canInvite(Long personaId) {
        return !participatingPersonaIds.contains(personaId);
    }
}
