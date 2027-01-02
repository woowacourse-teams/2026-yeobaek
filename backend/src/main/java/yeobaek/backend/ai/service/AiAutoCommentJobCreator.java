package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiParticipantInvitation;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AutoCommentSegments;
import yeobaek.backend.ai.domain.CoveredRanges;
import yeobaek.backend.ai.repository.AiAutoCommentJobRepository;
import yeobaek.backend.ai.repository.AiParticipantInvitationRepository;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.ClubProgressChange;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubProgressChangeRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.ClubAnalyticsEvent;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiAutoCommentJobCreator {

    private final ClubProgressChangeRepository progressChanges;
    private final AiParticipantInvitationRepository invitations;
    private final AiAutoCommentJobRepository jobs;
    private final AiParticipantRepository participants;
    private final ClubRepository clubs;
    private final ClubMemberRepository clubMembers;
    private final PassageRepository passages;
    private final ApplicationEventPublisher eventPublisher;

    // 참여자 행 잠금을 얻은 뒤 다른 작업 생성 트랜잭션이 커밋한 작업까지 보고 겹침을 판단하도록 READ COMMITTED로 읽는다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createJobsForPendingProgressChange() {
        progressChanges.findOldestUnfailedForUpdate().ifPresent(change -> {
            createJobsForEvent(change.getId(), () -> createJobsForProgressChange(change));
            progressChanges.delete(change);
        });
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void createJobsForPendingInvitation() {
        invitations.findOldestUnfailedForUpdate().ifPresent(invitation -> {
            createJobsForEvent(invitation.getId(), () -> createJobsForInvitation(invitation));
            invitations.delete(invitation);
        });
    }

    @Transactional
    public void markProgressChangeFailed(Long progressChangeId) {
        progressChanges.markFailed(progressChangeId, LocalDateTime.now());
    }

    @Transactional
    public void markInvitationFailed(Long invitationId) {
        invitations.markFailed(invitationId, LocalDateTime.now());
    }

    private void createJobsForEvent(Long eventId, Runnable jobCreation) {
        try {
            jobCreation.run();
        } catch (RuntimeException exception) {
            throw new AutoCommentJobCreationException(eventId, exception);
        }
    }

    // 답변 게시·추방과 같은 순서(참여자 행 → 작업 행)로 잠가 교착 상태를 피한다. 여러 참여자는 id 순서로 잠근다.
    // 구간은 책 본문에만 의존하므로 잠금 전에 계산해, 같은 AI의 게시·추방이 기다리는 시간을 줄인다.
    private void createJobsForProgressChange(ClubProgressChange change) {
        Long clubId = change.getClubId();
        if (!participants.existsByClubIdAndParticipatingTrue(clubId)) {
            return;
        }
        AutoCommentSegments segments = segmentsOf(requireClub(clubId));
        List<AiParticipant> lockedParticipants = participants.findParticipantsByClubIdForUpdate(clubId);
        int created = createJobs(lockedParticipants, segments.upcomingAfter(change.getPassageSequence()), "reading_progress");
        log.atInfo().addKeyValue(OPERATION, "aiAutoComment.createJobsForProgressChange").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue("progressChangeId", change.getId())
                .addKeyValue("passageSequence", change.getPassageSequence().value())
                .addKeyValue("aiParticipantCount", lockedParticipants.size()).addKeyValue("createdJobCount", created)
                .log("진도 변경으로 AI 자동 댓글 작업을 생성했습니다.");
    }

    private void createJobsForInvitation(AiParticipantInvitation invitation) {
        AiParticipant invited = invitation.getParticipant();
        AutoCommentSegments segments = segmentsOf(invited.getClub());
        participants.findParticipantByIdForUpdate(invited.getId())
                .ifPresent(lockedParticipant -> createJobsForInvitedParticipant(lockedParticipant, segments));
    }

    private void createJobsForInvitedParticipant(AiParticipant lockedParticipant, AutoCommentSegments segments) {
        Club club = lockedParticipant.getClub();
        Set<PassageRange> ranges = new LinkedHashSet<>();
        for (ClubMember member : clubMembers.findAllJoinedWithMemberByClubId(club.getId())) {
            ranges.addAll(segments.upcomingAfter(member.getLastReadPassage()));
        }
        int created = createJobs(List.of(lockedParticipant), List.copyOf(ranges), "invitation");
        log.atInfo().addKeyValue(OPERATION, "aiAutoComment.createJobsForInvitation").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, club.getId())
                .addKeyValue("aiParticipantId", lockedParticipant.getId()).addKeyValue("createdJobCount", created)
                .log("초대된 AI의 자동 댓글 작업을 생성했습니다.");
    }

    private int createJobs(List<AiParticipant> lockedParticipants, List<PassageRange> candidates,
                           String trigger) {
        if (candidates.isEmpty()) {
            return 0;
        }

        int created = 0;
        for (AiParticipant participant : lockedParticipants) {
            created += createJobsForNewRanges(participant, candidates, trigger);
        }
        return created;
    }

    private int createJobsForNewRanges(AiParticipant participant, List<PassageRange> candidates, String trigger) {
        Long participantId = participant.getId();
        CoveredRanges covered = new CoveredRanges(jobs.findAllByAiParticipantId(participantId));
        List<PassageRange> newRanges = covered.uncoveredAmong(candidates);
        LocalDateTime createdAt = LocalDateTime.now();
        for (PassageRange range : newRanges) {
            AiAutoCommentJob job = jobs.save(new AiAutoCommentJob(participantId, range, createdAt));
            Long clubId = participant.getClub().getId();
            eventPublisher.publishEvent(new ClubAnalyticsEvent(clubId, AnalyticsEvent.aiAutoCommentEligible(
                    clubId, participant.getPersona().getId(), participantId, job.getId(), range.from(), range.to(),
                    trigger)));
        }
        return newRanges.size();
    }

    private Club requireClub(Long clubId) {
        return clubs.findById(clubId)
                .orElseThrow(() -> new IllegalStateException("진도 변경의 모임이 존재하지 않습니다: clubId=" + clubId));
    }

    private AutoCommentSegments segmentsOf(Club club) {
        return new AutoCommentSegments(passages.findCharacterCountsByBookId(club.getBook().getId()).stream()
                .map(Math::toIntExact)
                .toList());
    }
}
