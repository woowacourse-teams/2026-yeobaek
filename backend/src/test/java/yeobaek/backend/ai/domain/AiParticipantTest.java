package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.club.domain.Club;

class AiParticipantTest {

    private static final long CLUB_ID = 7L;

    @Test
    @DisplayName("추방된 AI는 해당 모임에 참여하지 않는다")
    void stopsParticipatingWhenExpelled() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        AiParticipant participant = new AiParticipant(club, new AiPersona("소크라테스", "profile", "지침"));

        assertThat(participant.participatesIn(CLUB_ID)).isTrue();

        participant.expel();

        assertThat(participant.participatesIn(CLUB_ID)).isFalse();
    }
}
