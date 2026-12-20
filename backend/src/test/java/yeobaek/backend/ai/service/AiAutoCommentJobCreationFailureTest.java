package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiParticipantInvitation;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiParticipantInvitationRepository;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.repository.ChapterRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubProgressChangeRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 작업 생성 트랜잭션의 실제 롤백 뒤 실패 기록이 남는지 확인하므로 테스트 트랜잭션을 사용하지 않는다.
class AiAutoCommentJobCreationFailureTest extends DatabaseCleaningIntegrationTest {

    private static final String ONE_SEGMENT_PASSAGE = "가".repeat(1500);

    @Autowired
    private BookManagementRepository bookRepository;
    @Autowired
    private ChapterRepository chapterRepository;
    @Autowired
    private PassageRepository passageRepository;
    @Autowired
    private ClubRepository clubRepository;
    @Autowired
    private MemberRepository memberRepository;
    @Autowired
    private ClubMemberRepository clubMemberRepository;
    @Autowired
    private AiPersonaRepository personaRepository;
    @Autowired
    private AiParticipantRepository participantRepository;
    @Autowired
    private AiParticipantInvitationRepository invitationRepository;
    @Autowired
    private ClubProgressChangeRepository progressChangeRepository;
    @Autowired
    private AiAutoCommentJobCreator jobCreator;
    @Autowired
    private AiAutoCommentJobs jobs;
    @Autowired
    private AiAutoCommentJobProcessor processor;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private TransactionTemplate transaction;
    private AiGenerationDispatcher<AiAutoCommentJobs.Work> dispatcher;
    private AiAutoCommentWorker worker;

    @BeforeEach
    void setUp() {
        transaction = new TransactionTemplate(transactionManager);
        dispatcher = AiGenerationDispatcher.create("test-auto-comment-", 1, jobs::claimPendingJob, processor::process);
        worker = new AiAutoCommentWorker(jobCreator, dispatcher);
    }

    @AfterEach
    void tearDown() {
        dispatcher.close();
    }

    /**
     * 목적: 계속 실패하는 이벤트 하나가 뒤에 쌓인 이벤트의 작업 생성을 막지 않게 한다.
     * 방법: 작업을 만들 수 없는 진도 변경 뒤에 정상 진도 변경을 쌓고, 실패한 변경은 실패로 남은 채 다음 변경으로 작업이 생성되는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 자동 댓글 작업 생성.
     */
    @Test
    @DisplayName("작업 생성에 실패한 진도 변경은 실패로 남기고 다음 진도 변경을 처리한다")
    void marksFailedProgressChangeAndHandlesNext() {
        Fixture broken = transaction.execute(status -> createClub("문단 없는 모임", "BROKE1", 0));
        Fixture healthy = transaction.execute(status -> createClub("정상 모임", "HEALT1", 3));
        transaction.executeWithoutResult(status -> {
            progressChangeRepository.record(broken.clubMemberId(), 1, LocalDateTime.now());
            progressChangeRepository.record(healthy.clubMemberId(), 1, LocalDateTime.now());
        });

        worker.createJobsForProgressChange();
        worker.createJobsForProgressChange();

        assertThat(jdbcTemplate.queryForList("""
                select club_member_id from club_progress_changes where failed_at is not null
                """, Long.class)).containsExactly(broken.clubMemberId());
        assertThat(jdbcTemplate.queryForObject("select count(*) from club_progress_changes", Long.class))
                .isOne();
        assertThat(rangesOf(healthy.participantId())).containsExactly(new PassageRange(2, 2), new PassageRange(3, 3));
    }

    @Test
    @DisplayName("작업 생성에 실패한 AI 초대는 실패로 남기고 다음 AI 초대를 처리한다")
    void marksFailedInvitationAndHandlesNext() {
        Fixture broken = transaction.execute(status -> createClub("문단 없는 모임", "BROKE2", 0));
        Fixture healthy = transaction.execute(status -> createClub("정상 모임", "HEALT2", 3));
        transaction.executeWithoutResult(status -> {
            invite(broken.participantId());
            invite(healthy.participantId());
        });

        worker.createJobsForInvitation();
        worker.createJobsForInvitation();

        assertThat(jdbcTemplate.queryForList("""
                select ai_participant_id from ai_participant_invitations where failed_at is not null
                """, Long.class)).containsExactly(broken.participantId());
        assertThat(jdbcTemplate.queryForObject("select count(*) from ai_participant_invitations", Long.class))
                .isOne();
        assertThat(rangesOf(healthy.participantId())).containsExactly(new PassageRange(1, 1), new PassageRange(2, 2));
    }

    private Fixture createClub(String name, String joinCode, int passageCount) {
        Book book = bookRepository.save(new Book(new BookTitle(name + " 도서"), null, null, Math.max(passageCount, 1),
                null, null, null, null, null));
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("1장"), 1));
        for (int sequence = 1; sequence <= passageCount; sequence++) {
            passageRepository.save(new Passage(chapter, sequence, List.of(new SentenceContent(ONE_SEGMENT_PASSAGE))));
        }
        Club club = clubRepository.save(new Club(new ClubName(name), book, new JoinCode(joinCode)));
        Member member = memberRepository.save(new Member(new Nickname(joinCode)));
        ClubMember clubMember = clubMemberRepository.save(new ClubMember(member, club));
        AiPersona persona = personaRepository.save(new AiPersona(joinCode, "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다"));
        AiParticipant participant = participantRepository.save(new AiParticipant(club, persona));
        return new Fixture(clubMember.getId(), participant.getId());
    }

    private void invite(Long participantId) {
        AiParticipant participant = participantRepository.findById(participantId).orElseThrow();
        invitationRepository.save(new AiParticipantInvitation(participant, LocalDateTime.now()));
    }

    private List<PassageRange> rangesOf(Long participantId) {
        return jdbcTemplate.query("""
                select from_passage_sequence, to_passage_sequence from ai_auto_comment_jobs
                where ai_participant_id = ? order by id
                """, (row, index) -> new PassageRange(row.getInt(1), row.getInt(2)), participantId);
    }

    private record Fixture(Long clubMemberId, Long participantId) {
    }
}
