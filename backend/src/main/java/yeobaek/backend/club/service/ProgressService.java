package yeobaek.backend.club.service;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.dto.ProgressResponse;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.NotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProgressService {

    private static final int SENTENCE_START_CHARACTER_OFFSET = 0;

    private final ClubRepository clubRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final PassageRepository passageRepository;

    @Transactional
    public ProgressResponse updateProgress(Long memberId, Long clubId, Long passageId) {
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", passageId).log("진도를 갱신합니다.");
        Club club = findClub(clubId);
        ClubMember clubMember = findClubMember(memberId, clubId);
        clubMember.ensureJoined();
        Passage passage = findPassage(clubId, passageId);
        club.ensureReadablePassage(passage);
        ReadingPosition position = ReadingPosition.of(
                passage, passage.getSentences().getFirst(), SENTENCE_START_CHARACTER_OFFSET);
        clubMember.updateProgress(position, LocalDateTime.now());
        var response = new ProgressResponse(
                passage.getSequence().value(), clubMember.progressRate(), clubMember.getLastReadAt());
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("progressRate", response.progressRate()).log("진도를 갱신했습니다.");
        return response;
    }

    private Club findClub(Long clubId) {
        return clubRepository.findById(clubId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.CLUB_NOT_FOUND,
                        "진도를 갱신할 모임이 존재하지 않습니다: clubId=" + clubId,
                        Map.of(CLUB_ID, clubId.toString())));
    }

    private ClubMember findClubMember(Long memberId, Long clubId) {
        return clubMemberRepository.findByMemberIdAndClubId(memberId, clubId)
                .orElseThrow(() -> new ForbiddenException(
                        ErrorCode.NOT_CLUB_MEMBER,
                        "모임에 참여 중인 회원만 진도를 갱신할 수 있습니다: clubId=" + clubId,
                        Map.of(CLUB_ID, clubId.toString())));
    }

    private Passage findPassage(Long clubId, Long passageId) {
        return passageRepository.findById(passageId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PASSAGE_NOT_FOUND,
                        "진도를 갱신할 본문이 존재하지 않습니다: passageId=" + passageId,
                        Map.of(CLUB_ID, clubId.toString(),
                                "passageId", passageId.toString())));
    }
}
