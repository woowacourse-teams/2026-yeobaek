package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;

class ClubAiParticipantsTest {

    private static final long CLUB_ID = 2L;
    private static final long PERSONA_ID = 3L;

    private AiPersona persona;
    private ClubAiParticipants participants;

    @BeforeEach
    void setUp() {
        Club club = mock(Club.class);
        given(club.getId()).willReturn(CLUB_ID);
        persona = new AiPersona("독서 친구", "book-covers/ai-personas/image", "함께 생각한다");
        ReflectionTestUtils.setField(persona, "id", PERSONA_ID);
        participants = new ClubAiParticipants(club, List.of(new AiParticipant(club, persona)));
    }

    @Test
    @DisplayName("이미 참여 중인 페르소나는 초대할 수 없다고 판단한다")
    void marksParticipatingPersonaAsNotInvitable() {
        assertThat(participants.canInvite(persona.getId())).isFalse();
    }

    @Test
    @DisplayName("이미 참여 중인 페르소나를 다시 초대하면 거절한다")
    void rejectsDuplicateParticipation() {
        assertThatThrownBy(() -> participants.invite(persona))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_ALREADY_PARTICIPATING));
    }

}
