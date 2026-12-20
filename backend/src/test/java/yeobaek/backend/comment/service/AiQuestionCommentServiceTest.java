package yeobaek.backend.comment.service;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiGenerationSource;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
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
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.IntegrationTest;
import yeobaek.backend.support.LogCapture;

class AiQuestionCommentServiceTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private CommentService commentService;
    @Autowired
    private CommentRepository comments;
    @Autowired
    private AiReplyJobRepository jobs;

    private Member writer;
    private Club club;
    private AiParticipant participant;
    private Comment question;

    @BeforeEach
    void saveQuestion() {
        var book = new Book(new BookTitle("질문을 지울 책"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문을 남긴 문장")));
        entityManager.persist(passage);
        writer = new Member(new Nickname("질문 작성자"));
        entityManager.persist(writer);
        club = new Club(new ClubName("질문 삭제 모임"), book, new JoinCode("AIDEL1"));
        entityManager.persist(club);
        var membership = new ClubMember(writer, club);
        entityManager.persist(membership);
        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "친절하게 답한다");
        entityManager.persist(persona);
        participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        question = Comment.question(membership, passage.getSentences().getFirst(),
                new CommentContent("이 문장은 무슨 뜻인가요?"), participant);
        entityManager.persist(question);
    }

    @Test
    @DisplayName("AI 질문 작성 완료 로그는 질문 여부와 대상 AI를 기록하고 질문 원문을 제외한다")
    void logAiQuestionCreation() {
        flushAndClear();

        try (var logs = new LogCapture(CommentService.class.getName())) {
            commentService.createV2(writer.getId(), club.getId(), question.getSentenceId(),
                    new CommentContent("두 번째 질문입니다."), participant.getId());

            var event = logs.event("comment.create", "success");
            assertThat(List.of(logs.field(event, "aiQuestion"), logs.field(event, "aiParticipantId")))
                    .containsExactly(true, participant.getId());
            assertThat(logs.structuredText()).doesNotContain("두 번째 질문입니다.");
        }
    }

    @Test
    @DisplayName("답변을 기다리는 질문을 삭제하면 답변 작업을 취소한다")
    void cancelsPendingJobWhenQuestionIsDeleted() {
        var job = new AiReplyJob(club.getId(), question.getId(), writer.getId(), participant.getId(),
                LocalDateTime.now());
        entityManager.persist(job);
        flushAndClear();

        commentService.delete(writer.getId(), question.getId());
        flushAndClear();

        assertThat(jobs.findById(job.getId())).get()
                .extracting(AiReplyJob::getStatus)
                .isEqualTo(AiReplyJob.Status.CANCELLED);
    }

    @Test
    @DisplayName("답변이 게시된 질문을 삭제해도 AI 답변과 완료 상태는 남는다")
    void retainsPublishedReplyWhenQuestionIsDeleted() {
        var reply = Comment.aiReply(question, participant, new CommentContent("함께 생각해 봅시다."));
        entityManager.persist(reply);
        var job = new AiReplyJob(club.getId(), question.getId(), writer.getId(), participant.getId(),
                LocalDateTime.now());
        job.startProcessing(LocalDateTime.now());
        entityManager.persist(job);
        entityManager.flush();
        jobs.succeed(job.getId(), reply.getId(), AiGenerationSource.OPENAI, "gpt-4.1-mini");
        flushAndClear();

        commentService.delete(writer.getId(), question.getId());
        flushAndClear();

        assertThat(comments.findById(question.getId())).isEmpty();
        assertThat(comments.findById(reply.getId())).isPresent();
        assertThat(jobs.findById(job.getId())).get()
                .extracting(AiReplyJob::getStatus)
                .isEqualTo(AiReplyJob.Status.SUCCEEDED);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
