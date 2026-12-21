package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

class AiParticipantTest {

    private static final long CLUB_ID = 7L;

    private Club club;
    private AiParticipant participant;

    @BeforeEach
    void setUp() {
        club = mock(Club.class);
        participant = new AiParticipant(club, new AiPersona("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "지침"));
    }

    @Test
    @DisplayName("추방된 AI는 해당 모임에 참여하지 않는다")
    void stopsParticipatingWhenExpelled() {
        given(club.getId()).willReturn(CLUB_ID);
        assertThat(participant.participatesIn(CLUB_ID)).isTrue();

        participant.expel();

        assertThat(participant.participatesIn(CLUB_ID)).isFalse();
    }

    @Test
    @DisplayName("추방된 AI를 다시 참여시키면 같은 모임에 다시 참여한다")
    void participatesAgainWhenRejoined() {
        given(club.getId()).willReturn(CLUB_ID);
        participant.expel();

        participant.rejoin();

        assertThat(participant.participatesIn(CLUB_ID)).isTrue();
    }

    @Test
    @DisplayName("이미 참여 중인 AI는 다시 참여시킬 수 없다")
    void rejectsRejoinWhileParticipating() {
        assertThatThrownBy(participant::rejoin)
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_ALREADY_PARTICIPATING));
    }
}
