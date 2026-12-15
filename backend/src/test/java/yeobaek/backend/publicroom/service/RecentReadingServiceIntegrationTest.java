package yeobaek.backend.publicroom.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.repository.ChapterRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.publicroom.domain.PublicRoom;
import yeobaek.backend.publicroom.domain.PublicRoomMember;
import yeobaek.backend.publicroom.dto.ClubReadingSpaceResponse;
import yeobaek.backend.publicroom.dto.PublicRoomReadingSpaceResponse;
import yeobaek.backend.publicroom.repository.PublicRoomMemberRepository;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.support.IntegrationTest;

class RecentReadingServiceIntegrationTest extends IntegrationTest {

    @Autowired
    private RecentReadingService recentReadingService;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private BookManagementRepository bookRepository;
    @Autowired
    private ChapterRepository chapterRepository;
    @Autowired
    private PassageRepository passageRepository;
    @Autowired
    private ClubRepository clubRepository;
    @Autowired
    private ClubMemberRepository clubMemberRepository;
    @Autowired
    private PublicRoomRepository publicRoomRepository;
    @Autowired
    private PublicRoomMemberRepository publicRoomMemberRepository;
    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("여러 모임과 공개방의 읽기 기록 중 가장 최근 기록을 반환한다")
    void findsLatestStoredReadingAcrossSpaces() {
        Member reader = memberRepository.save(new Member(new Nickname("독자")));
        ReadingSpace older = createReadingSpace("첫 번째 도서", "READ01");
        ReadingSpace newer = createReadingSpace("두 번째 도서", "READ02");
        LocalDateTime firstReadAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        LocalDateTime latestClubReadAt = firstReadAt.plusHours(3);
        ClubMember olderClub = new ClubMember(reader, older.club());
        olderClub.updateProgress(ReadingPosition.of(
                older.passage(), older.passage().getSentences().getFirst(), 0), firstReadAt);
        clubMemberRepository.save(olderClub);
        ClubMember newerClub = new ClubMember(reader, newer.club());
        newerClub.updateProgress(ReadingPosition.of(
                newer.passage(), newer.passage().getSentences().getFirst(), 0), latestClubReadAt);
        clubMemberRepository.save(newerClub);
        PublicRoomMember olderRoom = new PublicRoomMember(reader, older.publicRoom());
        olderRoom.updateProgress(ReadingPosition.of(
                older.passage(), older.passage().getSentences().getFirst(), 0), firstReadAt.plusHours(1));
        publicRoomMemberRepository.save(olderRoom);
        PublicRoomMember newerRoom = new PublicRoomMember(reader, newer.publicRoom());
        newerRoom.updateProgress(ReadingPosition.of(
                newer.passage(), newer.passage().getSentences().getFirst(), 0), firstReadAt.plusHours(2));
        publicRoomMemberRepository.save(newerRoom);
        entityManager.flush();
        entityManager.clear();

        var clubResult = recentReadingService.findRecent(reader.getId()).orElseThrow();

        assertThat(clubResult.space()).isEqualTo(new ClubReadingSpaceResponse(newer.club().getId(), newer.club().getName()));
        assertThat(clubResult.lastReadAt()).isEqualTo(latestClubReadAt);

        LocalDateTime latestPublicRoomReadAt = firstReadAt.plusHours(4);
        var savedRoom = publicRoomMemberRepository.findById(newerRoom.getId()).orElseThrow();
        Passage savedPassage = entityManager.getReference(Passage.class, newer.passage().getId());
        savedRoom.updateProgress(ReadingPosition.of(
                savedPassage, savedPassage.getSentences().getFirst(), 0), latestPublicRoomReadAt);
        entityManager.flush();
        entityManager.clear();

        var publicRoomResult = recentReadingService.findRecent(reader.getId()).orElseThrow();

        assertThat(publicRoomResult.space()).isEqualTo(new PublicRoomReadingSpaceResponse(newer.publicRoom().getId()));
        assertThat(publicRoomResult.lastReadAt()).isEqualTo(latestPublicRoomReadAt);
    }

    private ReadingSpace createReadingSpace(String title, String joinCode) {
        Book book = bookRepository.save(new Book(new BookTitle(title), null, null, 1, null, null, null, null, null));
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("첫 장"), 1));
        Passage passage = passageRepository.save(new Passage(chapter, 1, List.of(new SentenceContent("읽은 본문"))));
        Club club = clubRepository.save(new Club(new ClubName(title), book, new JoinCode(joinCode)));
        PublicRoom publicRoom = publicRoomRepository.save(new PublicRoom(book));
        return new ReadingSpace(club, publicRoom, passage);
    }

    private record ReadingSpace(Club club, PublicRoom publicRoom, Passage passage) {
    }
}
