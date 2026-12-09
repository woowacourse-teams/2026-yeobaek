package yeobaek.backend.club.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManagerFactory;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.repository.ChapterRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.dto.ProgressResponse;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.IntegrationTest;
import yeobaek.backend.support.NotFoundException;

class ProgressServiceTest extends IntegrationTest {

    @Autowired
    private ProgressService progressService;

    @Autowired
    private BookManagementRepository bookRepository;

    @Autowired
    private ChapterRepository chapterRepository;

    @Autowired
    private PassageRepository passageRepository;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private ClubRepository clubRepository;

    @Autowired
    private ClubMemberRepository clubMemberRepository;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Member reader;
    private Book book;
    private Club club;
    private ClubMember clubMember;
    private Passage second;
    private Passage fourth;

    @BeforeEach
    void setUp() {
        book = bookRepository.save(new Book(new BookTitle("운수 좋은 날"), null, 1924, 4, null, null, null, null, null));
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("1장"), 1));
        passageRepository.save(new Passage(chapter, 1, Collections.singletonList(new SentenceContent("본문 1"))));
        second = passageRepository.save(new Passage(chapter, 2, Collections.singletonList(new SentenceContent("본문 2"))));
        passageRepository.save(new Passage(chapter, 3, Collections.singletonList(new SentenceContent("본문 3"))));
        fourth = passageRepository.save(new Passage(chapter, 4, Collections.singletonList(new SentenceContent("본문 4"))));
        reader = memberRepository.save(new Member(new Nickname("민서")));
        club = clubRepository.save(new Club(new ClubName("1기"), book, new JoinCode("CODE01")));
        clubMember = clubMemberRepository.save(new ClubMember(reader, club));
    }

    @Test
    @DisplayName("진도를 보고하면 최근 열람 본문과 진도율이 갱신된다")
    void updateProgress() {
        ProgressResponse response = progressService.updateProgress(reader.getId(), club.getId(), fourth.getId());

        assertThat(response.lastReadPassageSequence()).isEqualTo(4);
        assertThat(response.progressRate()).isEqualTo(100);
        assertThat(response.lastReadAt()).isNotNull();
    }

    @Test
    @DisplayName("앞부분을 다시 읽으면 진도율이 후퇴한다 (PRD 3.4 트레이드오프)")
    void progressCanGoBackward() {
        progressService.updateProgress(reader.getId(), club.getId(), fourth.getId());

        ProgressResponse response = progressService.updateProgress(reader.getId(), club.getId(), second.getId());

        assertThat(response.lastReadPassageSequence()).isEqualTo(2);
        assertThat(response.progressRate()).isEqualTo(50);
        clubMemberRepository.flush();
        assertThat(jdbcTemplate.queryForObject("""
                select count(*) from club_member_last_reads where club_member_id = ?
                """, Long.class, clubMember.getId())).isOne();
    }

    @Test
    @DisplayName("모임 미소속 회원의 진도 보고는 거부된다")
    void rejectOutsider() {
        Member outsider = memberRepository.save(new Member(new Nickname("외부인")));

        assertThatThrownBy(() -> progressService.updateProgress(outsider.getId(), club.getId(), second.getId()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("탈퇴 회원의 진도 보고는 거부된다")
    void rejectLeftMemberProgress() {
        leaveClub();

        assertThatThrownBy(() -> progressService.updateProgress(reader.getId(), club.getId(), second.getId()))
                .isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("존재하지 않는 모임·본문의 진도 보고는 실패한다")
    void rejectUnknownTargets() {
        assertThatThrownBy(() -> progressService.updateProgress(reader.getId(), 999L, second.getId()))
                .isInstanceOf(NotFoundException.class);
        assertThatThrownBy(() -> progressService.updateProgress(reader.getId(), club.getId(), 999L))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    @DisplayName("삭제된 도서를 대상으로 진도를 갱신할 수 없다")
    void cannotUpdateProgressOfDeletedBook() {
        bookRepository.delete(book.getId());

        assertThatThrownBy(() -> progressService.updateProgress(reader.getId(), club.getId(), second.getId()))
                .isInstanceOf(BadRequestException.class)
                .extracting("code").isEqualTo(ErrorCode.BOOK_NOT_AVAILABLE);
    }

    @Test
    @DisplayName("모임의 도서가 지연 로딩 프록시로 남아 있어도 도서 일치 여부를 올바르게 판단한다")
    void updateProgressWorksWhenBookIsUninitializedProxy() {
        Club loadedClub = clubRepository.findById(club.getId()).orElseThrow();
        assertThat(entityManagerFactory.getPersistenceUnitUtil().isLoaded(loadedClub.getBook())).isFalse();

        ProgressResponse response = progressService.updateProgress(reader.getId(), club.getId(), fourth.getId());

        assertThat(response.lastReadPassageSequence()).isEqualTo(4);
        assertThat(response.progressRate()).isEqualTo(100);
    }

    @Test
    @DisplayName("모임의 도서에 속하지 않는 본문으로는 진도를 보고할 수 없다")
    void rejectPassageOfOtherBook() {
        Book otherBook = bookRepository.save(new Book(new BookTitle("다른 책"), null, null, 1, null, null, null, null, null));
        Chapter otherChapter = chapterRepository.save(new Chapter(otherBook, new ChapterTitle("1장"), 1));
        Passage otherPassage = passageRepository.save(new Passage(otherChapter, 1, Collections.singletonList(new SentenceContent("다른 본문"))));

        assertThatThrownBy(() -> progressService.updateProgress(reader.getId(), club.getId(), otherPassage.getId()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private void leaveClub() {
        ClubMember membership = clubMemberRepository
                .findByMemberIdAndClubId(reader.getId(), club.getId()).orElseThrow();
        membership.leave();
        clubMemberRepository.saveAndFlush(membership);
    }

}
