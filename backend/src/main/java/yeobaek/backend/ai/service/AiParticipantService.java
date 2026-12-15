package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.REASON;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiParticipantInvitation;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.ClubAiParticipants;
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
import yeobaek.backend.support.NotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiParticipantService {

    private final AiPersonaRepository personaRepository;
    private final AiParticipantRepository participantRepository;
    private final ClubRepository clubRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final AiProfileImageUrlResolver imageUrlResolver;
    private final AiReplyJobs replyJobs;
    private final AiAutoCommentJobs autoCommentJobs;
    private final AiParticipantInvitationRepository invitationRepository;
    private final CommentRepository commentRepository;

    @Transactional(readOnly = true)
    public List<AiPersonaResponse> findInvitable(Long memberId, Long clubId) {
        Club club = requireClubForAiParticipation(memberId, clubId);
        var participants = new ClubAiParticipants(
                club, participantRepository.findParticipantsByClubId(clubId));

        return personaRepository.findAll(Sort.by("id")).stream()
                .filter(persona -> participants.canInvite(persona.getId()))
                .map(persona -> new AiPersonaResponse(persona.getId(), persona.getName(),
                        imageUrlResolver.resolve(persona.getProfileImageKey())))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AiParticipantResponse> findParticipants(Long memberId, Long clubId) {
        requireClubForAiParticipation(memberId, clubId);

        return participantRepository.findParticipantsByClubId(clubId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public AiParticipantResponse invite(Long memberId, Long clubId, Long personaId) {
        Club club = requireClubForAiParticipation(memberId, clubId);
        AiPersona persona = personaRepository.findById(personaId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.AI_PERSONA_NOT_FOUND, "페르소나가 존재하지 않습니다."));

        // 재초대한 AI가 이전 댓글·질문과 자동 댓글 작업 범위를 이어 가도록, 기존 참여자 행이 있으면 복원한다.
        // 동시 초대 중 하나만 성공하도록 복원할 행은 기본 키로 잠그고, 새 행은 참여 유일 제약으로 막는다.
        // 모임·페르소나 조건으로 잠가 조회하면 행이 없을 때 인덱스 구간이 잠겨 동시 초대끼리 교착될 수 있어,
        // id는 잠그지 않고 읽는다.
        AiParticipant participant = participantRepository.findIdByClubIdAndPersonaId(clubId, personaId)
                .flatMap(participantRepository::findByIdForUpdate)
                .map(this::rejoin)
                .orElseGet(() -> join(club, persona));
        invitationRepository.save(new AiParticipantInvitation(participant, LocalDateTime.now()));
        return toResponse(participant);
    }

    private AiParticipant rejoin(AiParticipant participant) {
        participant.rejoin();
        return participant;
    }

    private AiParticipant join(Club club, AiPersona persona) {
        try {
            return participantRepository.saveAndFlush(new AiParticipant(club, persona));
        } catch (DataIntegrityViolationException exception) {
            throw translateParticipationConflict(exception);
        }
    }

    private RuntimeException translateParticipationConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception.getCause();
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation
                    && isOneParticipantPerPersonaConstraint(violation.getConstraintName())) {
                return new BadRequestException(ErrorCode.AI_ALREADY_PARTICIPATING, "이미 모임에 참여 중인 AI입니다.",
                        exception, Map.of(REASON, "concurrent_invitation"));
            }
            cause = cause.getCause();
        }
        return exception;
    }

    private boolean isOneParticipantPerPersonaConstraint(String constraintName) {
        return "uk_ai_participants_persona".equals(constraintName)
                || "ai_participants.uk_ai_participants_persona".equals(constraintName);
    }

    @Transactional
    public void expel(Long memberId, Long clubId, Long participantId, boolean deleteComments) {
        requireClubForAiParticipation(memberId, clubId);
        AiParticipant participant = getClubParticipantForUpdate(clubId, participantId);

        participant.expel();
        int cancelledJobCount = replyJobs.cancelForParticipant(participantId);
        int cancelledAutoCommentJobCount = autoCommentJobs.cancelForParticipant(participantId);
        int deletedCommentCount = deleteComments ? commentRepository.deleteAllByAiParticipantId(participantId) : 0;

        log.atInfo().addKeyValue(OPERATION, "aiParticipant.expel").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("aiParticipantId", participantId)
                .addKeyValue("deleteComments", deleteComments)
                .addKeyValue("cancelledJobCount", cancelledJobCount)
                .addKeyValue("cancelledAutoCommentJobCount", cancelledAutoCommentJobCount)
                .addKeyValue("deletedCommentCount", deletedCommentCount)
                .log("AI 참여자를 추방했습니다.");
    }

    @Transactional
    public AiParticipant getClubParticipantForUpdate(Long clubId, Long participantId) {
        return participantRepository.findParticipantByIdForUpdate(participantId)
                .filter(participant -> participant.participatesIn(clubId))
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.AI_PARTICIPANT_NOT_FOUND, "참여 중인 AI가 존재하지 않습니다."));
    }

    private Club requireClubForAiParticipation(Long memberId, Long clubId) {
        Club club = clubRepository.findById(clubId)
                .orElseThrow(() -> new NotFoundException(ErrorCode.CLUB_NOT_FOUND, "모임이 존재하지 않습니다."));

        if (!clubMemberRepository.existsJoinedByMemberIdAndClubId(memberId, clubId)) {
            throw new BadRequestException(ErrorCode.NOT_CLUB_MEMBER, "모임에 참여 중인 회원만 AI를 관리할 수 있습니다.");
        }

        club.ensureBookAvailable();
        return club;
    }

    private AiParticipantResponse toResponse(AiParticipant participant) {
        AiPersona persona = participant.getPersona();

        return new AiParticipantResponse(participant.getId(), persona.getId(), persona.getName(),
                imageUrlResolver.resolve(persona.getProfileImageKey()));
    }
}
