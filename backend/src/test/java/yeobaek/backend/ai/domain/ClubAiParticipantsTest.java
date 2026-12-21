package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.club.domain.Club;

class ClubAiParticipantsTest {

    private static final long CLUB_ID = 2L;
    private static final long PERSONA_ID = 3L;

    private AiPersona persona;
    private ClubAiParticipants participants;

    @BeforeEach
    void setUp() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다");
        ReflectionTestUtils.setField(persona, "id", PERSONA_ID);
        participants = new ClubAiParticipants(club, List.of(new AiParticipant(club, persona)));
    }

    @Test
    @DisplayName("이미 참여 중인 페르소나는 초대할 수 없다고 판단한다")
    void marksParticipatingPersonaAsNotInvitable() {
        assertThat(participants.canInvite(persona.getId())).isFalse();
    }
}
