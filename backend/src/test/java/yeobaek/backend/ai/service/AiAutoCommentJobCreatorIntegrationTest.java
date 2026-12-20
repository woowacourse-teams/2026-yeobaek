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
import yeobaek.backend.ai.domain.AiParticipantInvitation;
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
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.IntegrationTest;
import yeobaek.backend.support.LogCapture;

class AiAutoCommentJobCreatorIntegrationTest extends IntegrationTest {

    private static final int PASSAGE_COUNT = 8;
    private static final String ONE_SEGMENT_PASSAGE = "가".repeat(1500);

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiAutoCommentJobCreator jobCreator;
    @Autowired
    private ClubProgressChangeRepository progressChanges;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private CommentRepository comments;
    @Autowired
    private AiAutoCommentJobs autoCommentJobs;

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
            Passage passage = new Passage(chapter, sequence, List.of(new SentenceContent(ONE_SEGMENT_PASSAGE)));
            entityManager.persist(passage);
            passages.add(passage);
        }
        club = new Club(new ClubName("자동 댓글 모임"), book, new JoinCode("AUTO01"));
        entityManager.persist(club);
        participant = invite("소크라테스");
    }

    @Test
    @DisplayName("진도 변경을 소비해 삭제하고, 참여 중인 AI마다 갱신된 진도의 다음 두 구간에 작업을 만든다")
    void createsJobsForNextTwoSegmentsOfEachParticipatingAi() {
        AiParticipant other = invite("셜록 홈즈");
        AiParticipant expelled = invite("추방된 AI");
        expelled.expel();
        recordProgress(join("앞선 독자"), 2);

        jobCreator.createJobsForPendingProgressChange();

        assertThat(rangesOf(participant)).containsExactly(new PassageRange(3, 3), new PassageRange(4, 4));
        assertThat(rangesOf(other)).containsExactly(new PassageRange(3, 3), new PassageRange(4, 4));
        assertThat(rangesOf(expelled)).isEmpty();
        assertThat(remainingProgressChanges()).isZero();
    }

    @Test
    @DisplayName("진도 변경 작업 생성 로그는 모임, 진도, 참여 중인 AI 수, 생성한 작업 수를 남긴다")
    void logsJobCreationForProgressChange() {
        invite("셜록 홈즈");
        recordProgress(join("앞선 독자"), 2);

        try (var logs = new LogCapture(AiAutoCommentJobCreator.class.getName())) {
            jobCreator.createJobsForPendingProgressChange();

            var event = logs.event("aiAutoComment.createJobsForProgressChange", "success");
            assertThat(List.of(logs.field(event, "clubId"), logs.hasField(event, "progressChangeId"),
                    logs.field(event, "passageSequence"), logs.field(event, "aiParticipantCount"),
                    logs.field(event, "createdJobCount")))
                    .containsExactly(club.getId(), true, 2, 2, 4);
        }
    }

    @Test
    @DisplayName("참여 중인 AI가 없는 모임의 진도 변경은 작업과 로그 없이 소비한다")
    void consumesProgressChangeOfClubWithoutAi() {
        participant.expel();
        recordProgress(join("독자"), 2);

        try (var logs = new LogCapture(AiAutoCommentJobCreator.class.getName())) {
            jobCreator.createJobsForPendingProgressChange();

            assertThat(logs.events("aiAutoComment.createJobsForProgressChange")).isEmpty();
        }
        assertThat(rangesOf(participant)).isEmpty();
        assertThat(remainingProgressChanges()).isZero();
    }

    @Test
    @DisplayName("소비 전에 쌓인 진도 변경도 하나씩 처리해, 차례로 읽은 구간에는 모두 작업을 만든다")
    void createsJobsForEveryQueuedProgressChangeOfSequentialReading() {
        ClubMember reader = join("차례로 읽는 독자");
        for (int sequence = 1; sequence <= 5; sequence++) {
            recordProgress(reader, sequence);
        }

        createJobsForProgressChanges(5);

        assertThat(rangesOf(participant)).extracting(PassageRange::from).containsExactly(2, 3, 4, 5, 6, 7);
        assertThat(remainingProgressChanges()).isZero();
    }

    @Test
    @DisplayName("진도를 건너뛰면 건너뛴 구간에는 작업을 만들지 않는다")
    void doesNotCreateJobsForSkippedSegments() {
        ClubMember reader = join("건너뛰는 독자");
        recordProgress(reader, 1);
        recordProgress(reader, 5);

        createJobsForProgressChanges(2);

        assertThat(rangesOf(participant)).extracting(PassageRange::from).containsExactly(2, 3, 6, 7);
    }

    @Test
    @DisplayName("구간 정책이 바뀌어 이미 작업을 만든 범위와 겹치면 겹치는 구간은 다시 만들지 않는다")
    void skipsRangesOverlappingExistingJobs() {
        entityManager.persist(new AiAutoCommentJob(participant.getId(), new PassageRange(3, 4), LocalDateTime.now()));
        recordProgress(join("독자"), 1);

        jobCreator.createJobsForPendingProgressChange();

        assertThat(rangesOf(participant)).containsExactly(new PassageRange(3, 4), new PassageRange(2, 2));
    }

    @Test
    @DisplayName("추방하며 지운 자동 댓글의 범위에는 다시 작업을 만든다")
    void recreatesJobForRangeWhoseCommentWasDeleted() {
        Comment comment = Comment.aiAutoComment(passages.get(1).getSentences().getFirst(), participant,
                new CommentContent("함께 생각해 봐요."));
        entityManager.persist(comment);
        persistSucceededJob(new PassageRange(2, 2), comment.getId());
        comments.deleteAllByAiParticipantId(participant.getId());
        recordProgress(join("독자"), 1);

        jobCreator.createJobsForPendingProgressChange();

        assertThat(rangesOf(participant)).containsExactly(
                new PassageRange(2, 2), new PassageRange(2, 2), new PassageRange(3, 3));
    }

    @Test
    @DisplayName("추방하며 취소한 실패 작업의 범위에는 재초대 후 다시 작업을 만든다")
    void recreatesJobForFailedRangeCancelledOnExpulsion() {
        join("독자");
        persistJob(new PassageRange(1, 1), "FAILED", null);
        autoCommentJobs.cancelForParticipant(participant.getId());
        entityManager.persist(new AiParticipantInvitation(participant, LocalDateTime.now()));
        entityManager.flush();

        jobCreator.createJobsForPendingInvitation();

        assertThat(rangesOf(participant)).containsExactly(
                new PassageRange(1, 1), new PassageRange(1, 1), new PassageRange(2, 2));
    }

    @Test
    @DisplayName("AI 초대를 소비해 회원마다 현재 진도의 다음 구간에 작업을 만들고, 진도가 없는 회원은 책 처음을 기준으로 한다")
    void createsJobsForEveryMemberProgressOnInvitation() {
        recordProgress(join("앞선 독자"), 3);
        join("아직 읽지 않은 독자");
        entityManager.persist(new AiParticipantInvitation(participant, LocalDateTime.now()));
        entityManager.flush();

        try (var logs = new LogCapture(AiAutoCommentJobCreator.class.getName())) {
            jobCreator.createJobsForPendingInvitation();

            var event = logs.event("aiAutoComment.createJobsForInvitation", "success");
            assertThat(List.of(logs.field(event, "clubId"), logs.field(event, "aiParticipantId"),
                    logs.field(event, "createdJobCount")))
                    .containsExactly(club.getId(), participant.getId(), 4);
        }
        assertThat(rangesOf(participant)).containsExactlyInAnyOrder(
                new PassageRange(4, 4), new PassageRange(5, 5), new PassageRange(1, 1), new PassageRange(2, 2));
        assertThat(remainingInvitations()).isZero();
    }

    @Test
    @DisplayName("동시 재초대로 같은 AI의 초대가 두 번 쌓여도 같은 구간에는 작업을 한 번만 만든다")
    void createsJobsOnceForDuplicatedInvitations() {
        join("독자");
        entityManager.persist(new AiParticipantInvitation(participant, LocalDateTime.now()));
        entityManager.persist(new AiParticipantInvitation(participant, LocalDateTime.now()));
        entityManager.flush();

        jobCreator.createJobsForPendingInvitation();
        jobCreator.createJobsForPendingInvitation();

        assertThat(rangesOf(participant)).containsExactly(new PassageRange(1, 1), new PassageRange(2, 2));
        assertThat(remainingInvitations()).isZero();
    }

    @Test
    @DisplayName("추방된 AI의 초대는 작업을 만들지 않고 소비한다")
    void discardsInvitationOfExpelledAi() {
        join("독자");
        entityManager.persist(new AiParticipantInvitation(participant, LocalDateTime.now()));
        participant.expel();
        entityManager.flush();

        jobCreator.createJobsForPendingInvitation();

        assertThat(rangesOf(participant)).isEmpty();
        assertThat(remainingInvitations()).isZero();
    }

    private void persistSucceededJob(PassageRange range, Long commentId) {
        persistJob(range, "SUCCEEDED", commentId);
    }

    private void persistJob(PassageRange range, String status, Long commentId) {
        AiAutoCommentJob job = new AiAutoCommentJob(participant.getId(), range, LocalDateTime.now());
        entityManager.persist(job);
        entityManager.flush();
        jdbcTemplate.update("update ai_auto_comment_jobs set status = ?, comment_id = ? where id = ?",
                status, commentId, job.getId());
        entityManager.detach(job);
    }

    private void createJobsForProgressChanges(int count) {
        for (int processed = 0; processed < count; processed++) {
            jobCreator.createJobsForPendingProgressChange();
            entityManager.flush();
        }
    }

    private Long remainingProgressChanges() {
        entityManager.flush();
        return jdbcTemplate.queryForObject("select count(*) from club_progress_changes", Long.class);
    }

    private Long remainingInvitations() {
        entityManager.flush();
        return jdbcTemplate.queryForObject("select count(*) from ai_participant_invitations", Long.class);
    }

    private AiParticipant invite(String name) {
        AiPersona persona = new AiPersona(name, "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다");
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
