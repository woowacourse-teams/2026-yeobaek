package yeobaek.backend.ai.service;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;

import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiAutoCommentPlanRequest;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AutoCommentSegments;
import yeobaek.backend.ai.repository.AiAutoCommentJobRepository;
import yeobaek.backend.ai.repository.AiAutoCommentPlanRequestRepository;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.ContentSequence;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubProgressChangeRepository;
import yeobaek.backend.club.repository.ClubRepository;

/**
 * 진도 변경과 AI 초대를 받아 어떤 AI가 어느 본문 범위에 자동 댓글을 남길지 정한다.
 * 같은 AI 참여자의 계획은 참여자 행 잠금으로 직렬화하고, 이미 계획한 범위와 겹치면 건너뛴다.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AiAutoCommentPlanner {

    private final ClubProgressChangeRepository progressChanges;
    private final AiAutoCommentPlanRequestRepository planRequests;
    private final AiAutoCommentJobRepository jobs;
    private final AiParticipantRepository participants;
    private final ClubRepository clubs;
    private final ClubMemberRepository clubMembers;
    private final PassageRepository passages;

    /**
     * 소비되지 않은 진도 변경 하나를 꺼내 소비 처리한다. 진도 갱신을 오래 막지 않도록 바로 커밋한다.
     */
    @Transactional
    public Optional<ProgressSignal> claimProgressChange() {
        return progressChanges.findNextPendingForUpdate().map(change -> {
            change.consume();
            return new ProgressSignal(change.getClubId(), change.getPassageSequence());
        });
    }

    // 참여자 행 잠금을 얻은 뒤 다른 계획 트랜잭션이 커밋한 작업까지 보고 겹침을 판단하도록 READ COMMITTED로 읽는다.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public int planForProgress(ProgressSignal signal) {
        List<AiParticipant> clubParticipants = participants.findParticipantsByClubId(signal.clubId());
        if (clubParticipants.isEmpty()) {
            return 0;
        }

        AutoCommentSegments segments = segmentsOf(requireClub(signal.clubId()));
        return plan(clubParticipants, segments.upcomingAfter(signal.passageSequence()));
    }

    /**
     * 초대 요청 하나를 꺼내, 모임 회원마다 현재 진도에서 곧 읽을 범위를 계획한다.
     * 요청 삭제와 작업 생성을 함께 커밋해 요청이 유실되지 않는다. 추방된 AI의 요청은 계획 없이 삭제된다.
     */
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public boolean planNextInvitation() {
        Optional<AiAutoCommentPlanRequest> request = planRequests.findNextForUpdate();
        request.ifPresent(this::planInvitation);
        return request.isPresent();
    }

    private void planInvitation(AiAutoCommentPlanRequest request) {
        planRequests.delete(request);
        AiParticipant participant = request.getParticipant();
        Club club = participant.getClub();
        AutoCommentSegments segments = segmentsOf(club);

        Set<PassageRange> ranges = new LinkedHashSet<>();
        for (ClubMember member : clubMembers.findAllJoinedWithMemberByClubId(club.getId())) {
            ranges.addAll(rangesFor(segments, member.getLastReadPassage()));
        }
        int created = plan(List.of(participant), List.copyOf(ranges));
        log.atInfo().addKeyValue(OPERATION, "aiAutoComment.planInvitation").addKeyValue(CLUB_ID, club.getId())
                .addKeyValue("aiParticipantId", participant.getId()).addKeyValue("createdJobCount", created)
                .log("초대된 AI의 자동 댓글 작업을 계획했습니다.");
    }

    private List<PassageRange> rangesFor(AutoCommentSegments segments, Passage lastRead) {
        if (lastRead == null) {
            return segments.opening();
        }
        return segments.upcomingAfter(lastRead.getSequence());
    }

    private int plan(List<AiParticipant> targets, List<PassageRange> ranges) {
        if (ranges.isEmpty()) {
            return 0;
        }

        int created = 0;
        // 답변 게시·추방과 같은 순서(참여자 행 → 작업 행)로 잠가 교착 상태를 피한다.
        List<Long> participantIds = targets.stream().map(AiParticipant::getId).sorted(Comparator.naturalOrder())
                .toList();
        for (Long participantId : participantIds) {
            if (participants.findParticipantByIdForUpdate(participantId).isEmpty()) {
                continue;
            }
            created += planRanges(participantId, ranges);
        }
        return created;
    }

    private int planRanges(Long participantId, List<PassageRange> ranges) {
        int created = 0;
        for (PassageRange range : ranges) {
            if (!jobs.existsOverlapping(participantId, range.from(), range.to())) {
                jobs.save(new AiAutoCommentJob(participantId, range));
                created++;
            }
        }
        return created;
    }

    private Club requireClub(Long clubId) {
        return clubs.findById(clubId)
                .orElseThrow(() -> new IllegalStateException("진도 변경의 모임이 존재하지 않습니다: clubId=" + clubId));
    }

    private AutoCommentSegments segmentsOf(Club club) {
        return new AutoCommentSegments(passages.findCharacterCountsByBookId(club.getBook().getId()));
    }

    public record ProgressSignal(Long clubId, ContentSequence passageSequence) {
    }
}
