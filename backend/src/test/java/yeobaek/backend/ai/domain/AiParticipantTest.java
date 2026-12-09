package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.club.domain.Club;

class AiParticipantTest {

    private static final long CLUB_ID = 7L;

    @Test
    @DisplayName("모임 없이 AI 참여자를 생성할 수 없다")
    void rejectsCreationWithoutClub() {
        AiPersona persona = new AiPersona("소크라테스", "profile", "지침");

        assertThatThrownBy(() -> new AiParticipant(null, persona))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("페르소나 없이 AI 참여자를 생성할 수 없다")
    void rejectsCreationWithoutPersona() {
        Club club = mock(Club.class);

        assertThatThrownBy(() -> new AiParticipant(club, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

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
