package yeobaek.backend.ai.domain;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

public final class ClubAiParticipants {

    private final Club club;
    private final Set<Long> participatingPersonaIds;

    public ClubAiParticipants(Club club, List<AiParticipant> participants) {
        this.club = club;
        this.participatingPersonaIds = participants.stream()
                .filter(participant -> participant.participatesIn(club.getId()))
                .map(participant -> participant.getPersona().getId())
                .collect(Collectors.toCollection(HashSet::new));
    }

    public boolean canInvite(Long personaId) {
        return !participatingPersonaIds.contains(personaId);
    }

    public AiParticipant invite(AiPersona persona) {
        if (!canInvite(persona.getId())) {
            throw new BadRequestException(ErrorCode.AI_ALREADY_PARTICIPATING, "이미 모임에 참여 중인 AI입니다.");
        }

        var participant = new AiParticipant(club, persona);
        participatingPersonaIds.add(persona.getId());
        return participant;
    }
}
