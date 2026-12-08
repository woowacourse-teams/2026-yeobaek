package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.CANCELLED;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.PENDING;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.PROCESSING;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.SUCCEEDED;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
import yeobaek.backend.ai.repository.AiReplyLookup;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AiReplyJobsTest {

    private static final long QUESTION_ID = 101L;
    private static final long WRITER_ID = 201L;

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiReplyJobs jobs;
    @Autowired
    private AiReplyJobRepository repository;

    private Long clubId;
    private AiParticipant participant;

    @BeforeEach
    void setUp() {
        var book = new Book(new BookTitle("AI 작업 테스트 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var club = new Club(new ClubName("독서 모임"), book, new JoinCode("AIJOB1"));
        entityManager.persist(club);
        var persona = new AiPersona("독서 친구", "profiles/ai-personas/image", "함께 생각한다");
        entityManager.persist(persona);
        participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        clubId = club.getId();
    }

    @Test
    @DisplayName("질문에 대한 답변 작업을 대기 상태로 등록한다")
    void enqueuesPendingJob() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());

        assertThat(repository.findReply(clubId, QUESTION_ID, WRITER_ID))
                .map(AiReplyLookup::status)
                .contains(PENDING);
    }

    @Test
    @DisplayName("대기 작업을 선점하면 처리 중으로 바뀐다")
    void marksClaimedJobAsProcessing() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());

        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

        assertThat(work).extracting(AiReplyJobs.Work::questionCommentId, AiReplyJobs.Work::aiParticipantId)
                .containsExactly(QUESTION_ID, participant.getId());
        assertThat(persistedStatus(work.id())).isEqualTo(PROCESSING);
    }

    @Test
    @DisplayName("이미 선점한 작업은 다시 선점할 수 없다")
    void doesNotClaimProcessingJobAgain() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());
        jobs.claimPendingJob().orElseThrow();

        assertThat(jobs.claimPendingJob()).isEmpty();
    }

    @Test
    @DisplayName("잠근 작업이 처리 중이면 참을 반환한다")
    void returnsTrueWhenLockedJobIsProcessing() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());
        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

        assertThat(jobs.lockProcessing(work.id())).isTrue();
    }

    @Test
    @DisplayName("잠근 작업이 취소 상태면 거짓을 반환한다")
    void returnsFalseWhenLockedJobIsCancelled() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());
        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
        jobs.cancel(work.id());

        assertThat(jobs.lockProcessing(work.id())).isFalse();
    }

    @Test
    @DisplayName("질문 ID로 취소하면 해당 질문의 처리 중인 작업을 취소한다")
    void cancelsProcessingJobForTheQuestion() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());
        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();

        jobs.cancelForQuestion(QUESTION_ID);

        assertThat(persistedStatus(work.id())).isEqualTo(CANCELLED);
    }

    @Test
    @DisplayName("질문 ID로 취소하면 해당 질문의 대기 작업을 취소한다")
    void cancelsPendingJobForTheQuestion() {
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());

        jobs.cancelForQuestion(QUESTION_ID);

        assertThat(repository.findReply(clubId, QUESTION_ID, WRITER_ID))
                .map(AiReplyLookup::status)
                .contains(CANCELLED);
    }

    @Test
    @DisplayName("질문 ID로 취소해도 완료된 답변 작업의 상태는 유지된다")
    void retainsSucceededJobWhenCancellingByQuestion() {
        AiReplyJobs.Work work = completeReplyJob();

        jobs.cancelForQuestion(work.questionCommentId());

        assertThat(persistedStatus(work.id())).isEqualTo(SUCCEEDED);
    }

    @Test
    @DisplayName("질문 ID로 취소해도 다른 질문의 대기 작업의 상태는 유지된다")
    void retainsPendingJobForAnotherQuestion() {
        long otherQuestionId = QUESTION_ID + 1;
        jobs.enqueue(clubId, QUESTION_ID, WRITER_ID, participant.getId());
        jobs.enqueue(clubId, otherQuestionId, WRITER_ID, participant.getId());

        jobs.cancelForQuestion(QUESTION_ID);

        assertThat(repository.findReply(clubId, otherQuestionId, WRITER_ID))
                .map(AiReplyLookup::status)
                .contains(PENDING);
    }

    private AiReplyJobs.Work completeReplyJob() {
        Club club = participant.getClub();
        var chapter = new Chapter(club.getBook(), new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문할 문장")));
        entityManager.persist(passage);
        var writer = new Member(new Nickname("질문한 회원"));
        entityManager.persist(writer);
        Comment question = Comment.question(new ClubMember(writer, club), passage.getSentences().getFirst(),
                new CommentContent("어떤 의미인가요?"), participant);
        entityManager.persist(question);
        Comment reply = Comment.aiReply(question, participant, new CommentContent("함께 생각해 봅시다."));
        entityManager.persist(reply);

        jobs.enqueue(clubId, question.getId(), writer.getId(), participant.getId());
        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
        jobs.succeed(work.id(), reply.getId());
        return work;
    }

    private AiReplyJob.Status persistedStatus(Long jobId) {
        entityManager.flush();
        entityManager.clear();
        return repository.findById(jobId).orElseThrow().getStatus();
    }
}
