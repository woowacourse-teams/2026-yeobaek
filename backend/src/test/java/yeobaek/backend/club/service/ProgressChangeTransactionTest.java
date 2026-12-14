package yeobaek.backend.club.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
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
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 진도 갱신 트랜잭션의 실제 롤백 결과를 확인하므로 테스트 트랜잭션을 사용하지 않는다.
class ProgressChangeTransactionTest extends DatabaseCleaningIntegrationTest {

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
    private MemberRepository memberRepository;
    @Autowired
    private ProgressService progressService;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 목적: 진도 변경이 유실되거나 갱신되지 않은 진도로 자동 댓글 작업이 생성되지 않게 한다.
     * 방법: 진도와 진도 변경 기록을 같은 트랜잭션에서 저장해 함께 롤백되는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 작업 생성.
     */
    @Test
    @DisplayName("진도 갱신이 롤백되면 진도 변경 기록도 남지 않는다")
    void rollsBackProgressChangeWithProgress() {
        var transaction = new TransactionTemplate(transactionManager);
        Fixture fixture = transaction.execute(status -> createFixture());

        transaction.executeWithoutResult(status -> {
            progressService.updateProgress(fixture.memberId(), fixture.clubId(), fixture.passageId());
            status.setRollbackOnly();
        });

        assertThat(List.of(
                jdbcTemplate.queryForObject("select count(*) from club_member_last_reads", Long.class),
                jdbcTemplate.queryForObject("select count(*) from club_progress_changes", Long.class)))
                .containsOnly(0L);
    }

    private Fixture createFixture() {
        Book book = bookRepository.save(new Book(new BookTitle("롤백되는 책"), null, null, 1,
                null, null, null, null, null));
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("첫 장"), 1));
        Passage passage = passageRepository.save(new Passage(chapter, 1, List.of(new SentenceContent("본문"))));
        Club club = clubRepository.save(new Club(new ClubName("롤백 모임"), book, new JoinCode("ROLL01")));
        Member reader = memberRepository.save(new Member(new Nickname("롤백 독자")));
        clubMemberRepository.save(new ClubMember(reader, club));
        return new Fixture(reader.getId(), club.getId(), passage.getId());
    }

    private record Fixture(Long memberId, Long clubId, Long passageId) {
    }
}
