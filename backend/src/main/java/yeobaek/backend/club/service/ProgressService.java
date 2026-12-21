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
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.dto.ProgressResponse;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubProgressChangeRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.NotFoundException;
import yeobaek.backend.support.InvalidRequestException;

@Service
@RequiredArgsConstructor
@Slf4j
public class ProgressService {

    private final ClubRepository clubRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final PassageRepository passageRepository;
    private final ClubProgressChangeRepository progressChangeRepository;

    @Transactional
    public ProgressResponse updateProgress(Long memberId, Long clubId, Long passageId) {
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress")
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("passageId", passageId).log("진도를 갱신합니다.");
        Club club = clubRepository.findById(clubId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.CLUB_NOT_FOUND,
                        "진도를 갱신할 모임이 존재하지 않습니다: clubId=" + clubId,
                        Map.of(CLUB_ID, clubId.toString())));
        ClubMember clubMember = clubMemberRepository
                .findJoinedByMemberIdAndClubId(memberId, clubId)
                .orElseThrow(() -> new ForbiddenException(
                        ErrorCode.NOT_CLUB_MEMBER,
                        "모임에 참여 중인 회원만 진도를 갱신할 수 있습니다: clubId=" + clubId,
                        Map.of(CLUB_ID, clubId.toString())));
        Passage passage = passageRepository.findById(passageId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PASSAGE_NOT_FOUND,
                        "진도를 갱신할 본문이 존재하지 않습니다: passageId=" + passageId,
                        Map.of(CLUB_ID, clubId.toString(),
                                "passageId", passageId.toString())));
        if (!club.isReading(passage)) {
            throw new InvalidRequestException(
                    "모임의 도서에 속하지 않는 본문입니다.",
                    Map.of(CLUB_ID, clubId.toString(),
                            "passageId", passageId.toString()));
        }
        club.ensureBookAvailable();
        LocalDateTime readAt = LocalDateTime.now();
        clubMember.updateProgress(passage, readAt);
        progressChangeRepository.record(clubMember.getId(), passage.getSequence().value(), readAt);
        var response = new ProgressResponse(
                passage.getSequence().value(), clubMember.progressRate(), clubMember.getLastReadAt());
        log.atInfo().addKeyValue(OPERATION, "progress.updateProgress").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId)
                .addKeyValue("progressRate", response.progressRate()).log("진도를 갱신했습니다.");
        return response;
    }
}
