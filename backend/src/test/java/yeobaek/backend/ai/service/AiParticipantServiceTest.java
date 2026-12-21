package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.ai.domain.AiParticipantInvitation;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.dto.AiParticipantResponse;
import yeobaek.backend.ai.dto.AiPersonaResponse;
import yeobaek.backend.ai.repository.AiParticipantInvitationRepository;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.LogCapture;
import yeobaek.backend.support.NotFoundException;

@ExtendWith(MockitoExtension.class)
class AiParticipantServiceTest {

    private static final long MEMBER_ID = 1L;
    private static final long CLUB_ID = 2L;
    private static final long PERSONA_ID = 3L;
    private static final long INVITABLE_PERSONA_ID = 4L;
    private static final long AI_PARTICIPANT_ID = 8L;
    private static final long OTHER_CLUB_ID = 99L;

    @Mock
    private AiPersonaRepository personaRepository;
    @Mock
    private AiParticipantRepository participantRepository;
    @Mock
    private ClubRepository clubRepository;
    @Mock
    private ClubMemberRepository clubMemberRepository;
    @Mock
    private AiProfileImageUrlResolver imageUrlResolver;
    @Mock
    private AiReplyJobs replyJobs;
    @Mock
    private CommentRepository commentRepository;
    @Mock
    private AiAutoCommentJobs autoCommentJobs;
    @Mock
    private AiParticipantInvitationRepository invitationRepository;
    @Mock
    private Club club;
    @InjectMocks
    private AiParticipantService service;

    private AiParticipant participant;

    @BeforeEach
    void setUp() {
        var persona = new AiPersona("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "질문으로 대화를 이끈다.");
        ReflectionTestUtils.setField(persona, "id", PERSONA_ID);
        participant = new AiParticipant(club, persona);
        ReflectionTestUtils.setField(participant, "id", AI_PARTICIPANT_ID);
    }

    @Test
    @DisplayName("모임에 참여 중인 페르소나를 제외한 페르소나를 초대할 수 있다")
    void findPersonasNotAlreadyParticipating() {
        allowMember();
        given(club.getId()).willReturn(CLUB_ID);
        var available = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174001", "친절하게 답한다.");
        ReflectionTestUtils.setField(available, "id", INVITABLE_PERSONA_ID);
        given(participantRepository.findParticipantsByClubId(CLUB_ID)).willReturn(List.of(participant));
        given(personaRepository.findAll(Sort.by("id"))).willReturn(List.of(participant.getPersona(), available));
        given(imageUrlResolver.resolve(available.getProfileImageKey())).willReturn("https://images.test/available");

        List<AiPersonaResponse> response = service.findInvitable(MEMBER_ID, CLUB_ID);

        assertThat(response).containsExactly(new AiPersonaResponse(INVITABLE_PERSONA_ID, "독서 친구", "https://images.test/available"));
    }

    @Test
    @DisplayName("선택한 페르소나를 모임에 초대하고 참여 정보를 반환한다")
    void inviteUsesSelectedPersona() {
        allowMember();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.of(participant.getPersona()));
        given(participantRepository.findByClubIdAndPersonaId(CLUB_ID, PERSONA_ID)).willReturn(Optional.empty());
        given(participantRepository.saveAndFlush(any(AiParticipant.class))).willAnswer(invocation -> {
            AiParticipant invited = invocation.getArgument(0);
            ReflectionTestUtils.setField(invited, "id", AI_PARTICIPANT_ID);
            return invited;
        });
        given(imageUrlResolver.resolve("123e4567-e89b-12d3-a456-426614174000")).willReturn("https://images.test/image");

        AiParticipantResponse response = service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID);

        assertThat(response)
                .extracting(AiParticipantResponse::aiParticipantId, AiParticipantResponse::personaId,
                        AiParticipantResponse::name, AiParticipantResponse::profileImageUrl)
                .containsExactly(AI_PARTICIPANT_ID, PERSONA_ID, "소크라테스", "https://images.test/image");
        assertInvitationRecordedFor(AI_PARTICIPANT_ID);
    }

    @Test
    @DisplayName("추방했던 페르소나를 다시 초대하면 새 참여자를 만들지 않고 기존 참여자를 복원한다")
    void restoresExpelledParticipantOnReinvitation() {
        allowMember();
        given(club.getId()).willReturn(CLUB_ID);
        participant.expel();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.of(participant.getPersona()));
        given(participantRepository.findByClubIdAndPersonaId(CLUB_ID, PERSONA_ID)).willReturn(Optional.of(participant));

        AiParticipantResponse response = service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID);

        assertThat(response.aiParticipantId()).isEqualTo(AI_PARTICIPANT_ID);
        assertThat(participant.participatesIn(CLUB_ID)).isTrue();
        verify(participantRepository, never()).saveAndFlush(any(AiParticipant.class));
        assertInvitationRecordedFor(AI_PARTICIPANT_ID);
    }

    @Test
    @DisplayName("복원한 참여 상태는 초대 기록을 저장하기 전에 DB에 반영한다")
    void flushesRestoredParticipantBeforeRecordingInvitation() {
        allowMember();
        participant.expel();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.of(participant.getPersona()));
        given(participantRepository.findByClubIdAndPersonaId(CLUB_ID, PERSONA_ID)).willReturn(Optional.of(participant));

        service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID);

        var order = inOrder(participantRepository, invitationRepository);
        order.verify(participantRepository).flush();
        order.verify(invitationRepository).save(any(AiParticipantInvitation.class));
    }

    @Test
    @DisplayName("이미 모임에 참여 중인 페르소나는 중복 초대할 수 없다")
    void rejectDuplicateActivePersona() {
        allowMember();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.of(participant.getPersona()));
        given(participantRepository.findByClubIdAndPersonaId(CLUB_ID, PERSONA_ID)).willReturn(Optional.of(participant));

        assertThatThrownBy(() -> service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_ALREADY_PARTICIPATING));
        verify(participantRepository, never()).saveAndFlush(any(AiParticipant.class));
        verifyNoInteractions(invitationRepository);
    }

    @Test
    @DisplayName("같은 페르소나를 동시에 처음 초대해 참여 유일 제약에 걸리면 중복 초대로 거절한다")
    void rejectsConcurrentFirstInvitation() {
        allowMember();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.of(participant.getPersona()));
        given(participantRepository.findByClubIdAndPersonaId(CLUB_ID, PERSONA_ID)).willReturn(Optional.empty());
        given(participantRepository.saveAndFlush(any(AiParticipant.class)))
                .willThrow(constraintViolation("ai_participants.uk_ai_participants_persona"));

        assertThatThrownBy(() -> service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_ALREADY_PARTICIPATING));
        verifyNoInteractions(invitationRepository);
    }

    @Test
    @DisplayName("참여 유일 제약이 아닌 저장 실패는 중복 초대로 바꾸지 않는다")
    void keepsOtherIntegrityViolation() {
        allowMember();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.of(participant.getPersona()));
        given(participantRepository.findByClubIdAndPersonaId(CLUB_ID, PERSONA_ID)).willReturn(Optional.empty());
        DataIntegrityViolationException failure = constraintViolation("fk_ai_participants_persona");
        given(participantRepository.saveAndFlush(any(AiParticipant.class))).willThrow(failure);

        assertThatThrownBy(() -> service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID)).isSameAs(failure);
    }

    @Test
    @DisplayName("존재하지 않는 페르소나를 초대할 수 없다")
    void rejectsInvitationForUnknownPersona() {
        allowMember();
        given(personaRepository.findById(PERSONA_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PERSONA_NOT_FOUND));
        verify(participantRepository, never()).save(any(AiParticipant.class));
    }

    @Test
    @DisplayName("모임 구성원이 아니면 AI를 초대할 수 없다")
    void nonMemberCannotInvite() {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));

        assertThatThrownBy(() -> service.invite(MEMBER_ID, CLUB_ID, PERSONA_ID))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.NOT_CLUB_MEMBER));
        verifyNoInteractions(personaRepository, participantRepository);
    }

    @Test
    @DisplayName("다른 모임의 AI 참여자는 질문 대상으로 찾을 수 없다")
    void rejectParticipantInOtherClub() {
        given(club.getId()).willReturn(OTHER_CLUB_ID);
        given(participantRepository.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));

        assertThatThrownBy(() -> service.getClubParticipantForUpdate(CLUB_ID, AI_PARTICIPANT_ID))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PARTICIPANT_NOT_FOUND));
    }

    @Test
    @DisplayName("추방 완료 로그는 취소한 답변·자동 댓글 작업 수와 삭제한 AI 댓글 수를 기록한다")
    void logExpulsionResultCounts() {
        allowMember();
        given(club.getId()).willReturn(CLUB_ID);
        given(participantRepository.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
        given(replyJobs.cancelForParticipant(AI_PARTICIPANT_ID)).willReturn(2);
        given(autoCommentJobs.cancelForParticipant(AI_PARTICIPANT_ID)).willReturn(3);
        given(commentRepository.deleteAllByAiParticipantId(AI_PARTICIPANT_ID)).willReturn(5);

        try (var logs = new LogCapture(AiParticipantService.class.getName())) {
            service.expel(MEMBER_ID, CLUB_ID, AI_PARTICIPANT_ID, true);

            var event = logs.event("aiParticipant.expel", "success");
            assertThat(List.of(logs.field(event, "aiParticipantId"), logs.field(event, "deleteComments"),
                    logs.field(event, "cancelledJobCount"), logs.field(event, "cancelledAutoCommentJobCount"),
                    logs.field(event, "deletedCommentCount")))
                    .containsExactly(AI_PARTICIPANT_ID, true, 2, 3, 5);
        }
    }

    @Test
    @DisplayName("이미 추방한 AI는 다시 추방할 수 없고 답변 작업과 댓글을 변경하지 않는다")
    void rejectExpellingParticipantAlreadyExpelled() {
        allowMember();
        participant.expel();
        given(participantRepository.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));

        assertThatThrownBy(() -> service.expel(MEMBER_ID, CLUB_ID, AI_PARTICIPANT_ID, true))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PARTICIPANT_NOT_FOUND));
        verifyNoInteractions(replyJobs, autoCommentJobs, commentRepository);
    }

    private void allowMember() {
        given(clubRepository.findById(CLUB_ID)).willReturn(Optional.of(club));
        given(clubMemberRepository.existsJoinedByMemberIdAndClubId(MEMBER_ID, CLUB_ID)).willReturn(true);
    }

    private void assertInvitationRecordedFor(Long participantId) {
        ArgumentCaptor<AiParticipantInvitation> invitation = ArgumentCaptor.forClass(AiParticipantInvitation.class);
        verify(invitationRepository).save(invitation.capture());
        assertThat(invitation.getValue().getParticipant().getId()).isEqualTo(participantId);
    }

    private DataIntegrityViolationException constraintViolation(String constraintName) {
        var violation = new ConstraintViolationException("제약 위반", new SQLException("제약 위반"), constraintName);
        return new DataIntegrityViolationException("저장 실패", new RuntimeException("중간 원인", violation));
    }
}
