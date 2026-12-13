package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiAutoCommentPlanRequest;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.repository.ClubProgressChangeRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.IntegrationTest;

class AiAutoCommentPlannerIntegrationTest extends IntegrationTest {

    // 문단마다 1000자라 문단 하나가 구간 하나다.
    private static final int PASSAGE_COUNT = 5;
    private static final String THOUSAND_CHARACTERS = "가".repeat(1000);

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiAutoCommentPlanner planner;
    @Autowired
    private ClubProgressChangeRepository progressChanges;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Club club;
    private List<Passage> passages;
    private AiParticipant participant;

    @BeforeEach
    void setUp() {
        Book book = new Book(new BookTitle("자동 댓글 도서"), null, null, PASSAGE_COUNT, null, null, null, null, null);
        entityManager.persist(book);
        Chapter chapter = new Chapter(book, new ChapterTitle("1장"), 1);
        entityManager.persist(chapter);
        passages = new ArrayList<>();
        for (int sequence = 1; sequence <= PASSAGE_COUNT; sequence++) {
            Passage passage = new Passage(chapter, sequence, List.of(new SentenceContent(THOUSAND_CHARACTERS)));
            entityManager.persist(passage);
            passages.add(passage);
        }
        club = new Club(new ClubName("자동 댓글 모임"), book, new JoinCode("AUTO01"));
        entityManager.persist(club);
        participant = invite("소크라테스");
    }

    @Test
    @DisplayName("진도 변경을 소비하고, 참여 중인 AI마다 갱신된 진도의 다음 두 구간을 계획한다")
    void plansNextTwoSegmentsForEachParticipatingAi() {
        AiParticipant other = invite("셜록 홈즈");
        AiParticipant expelled = invite("추방된 AI");
        expelled.expel();
        ClubMember reader = join("앞선 독자");
        recordProgress(reader, 2);

        AiAutoCommentPlanner.ProgressSignal signal = planner.claimProgressChange().orElseThrow();
        int created = planner.planForProgress(signal);

        assertThat(created).isEqualTo(4);
        assertThat(rangesOf(participant)).containsExactly(new PassageRange(3, 3), new PassageRange(4, 4));
        assertThat(rangesOf(other)).containsExactly(new PassageRange(3, 3), new PassageRange(4, 4));
        assertThat(rangesOf(expelled)).isEmpty();
        assertThat(planner.claimProgressChange()).isEmpty();
    }

    @Test
    @DisplayName("구간 정책이 바뀌어 이미 계획한 범위와 겹치면 겹치는 구간은 다시 만들지 않는다")
    void skipsRangesOverlappingExistingJobs() {
        entityManager.persist(new AiAutoCommentJob(participant.getId(), new PassageRange(3, 4)));
        recordProgress(join("독자"), 1);

        planner.planForProgress(planner.claimProgressChange().orElseThrow());

        assertThat(rangesOf(participant)).containsExactly(new PassageRange(3, 4), new PassageRange(2, 2));
    }

    @Test
    @DisplayName("초대 요청은 회원마다 현재 진도의 다음 구간을 계획하고, 진도가 없는 회원은 책 처음을 기준으로 한다")
    void plansInvitationForEveryMemberProgress() {
        recordProgress(join("앞선 독자"), 3);
        join("아직 읽지 않은 독자");
        entityManager.persist(new AiAutoCommentPlanRequest(participant));
        entityManager.flush();

        assertThat(planner.planNextInvitation()).isTrue();

        assertThat(rangesOf(participant)).containsExactlyInAnyOrder(
                new PassageRange(4, 4), new PassageRange(5, 5), new PassageRange(1, 1), new PassageRange(2, 2));
        assertThat(planner.planNextInvitation()).isFalse();
    }

    @Test
    @DisplayName("추방된 AI의 초대 요청은 계획 없이 삭제한다")
    void discardsInvitationOfExpelledAi() {
        join("독자");
        entityManager.persist(new AiAutoCommentPlanRequest(participant));
        participant.expel();
        entityManager.flush();

        assertThat(planner.planNextInvitation()).isTrue();

        assertThat(rangesOf(participant)).isEmpty();
        assertThat(jdbcTemplate.queryForObject("select count(*) from ai_auto_comment_plan_requests", Long.class))
                .isZero();
    }

    private AiParticipant invite(String name) {
        AiPersona persona = new AiPersona(name, "book-covers/ai-personas/image", "함께 생각한다");
        entityManager.persist(persona);
        AiParticipant invited = new AiParticipant(club, persona);
        entityManager.persist(invited);
        return invited;
    }

    private ClubMember join(String nickname) {
        Member member = new Member(new Nickname(nickname));
        entityManager.persist(member);
        ClubMember clubMember = new ClubMember(member, club);
        entityManager.persist(clubMember);
        return clubMember;
    }

    private void recordProgress(ClubMember reader, int passageSequence) {
        Passage passage = passages.get(passageSequence - 1);
        reader.updateProgress(passage, LocalDateTime.now());
        entityManager.flush();
        progressChanges.record(reader.getId(), passageSequence, LocalDateTime.now());
    }

    private List<PassageRange> rangesOf(AiParticipant target) {
        entityManager.flush();
        return jdbcTemplate.query("""
                select from_passage_sequence, to_passage_sequence from ai_auto_comment_jobs
                where ai_participant_id = ? order by id
                """, (row, index) -> new PassageRange(row.getInt(1), row.getInt(2)), target.getId());
    }
}
