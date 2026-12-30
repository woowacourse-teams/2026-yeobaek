package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.FAILED;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiProvider;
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
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;
import yeobaek.backend.support.analytics.AnalyticsEvent;
import yeobaek.backend.support.analytics.AnalyticsTracker;

// 게시 트랜잭션이 실제로 롤백된 뒤 별도 조회에서 댓글과 작업 상태를 확인한다.
class AiReplyPublicationTransactionTest extends DatabaseCleaningIntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private AiReplyJobs jobs;
    @Autowired
    private AiReplyJobProcessor processor;
    @Autowired
    private CommentRepository comments;
    @MockitoSpyBean
    private AiReplyJobRepository jobRepository;
    @MockitoBean
    private AiCommentGenerators generators;
    @MockitoBean
    private AnalyticsTracker analyticsTracker;

    /**
     * 목적: 답변 게시 도중 실패하면 완료 기록 없이 답변 댓글만 남는 것을 방지한다.
     * 방법: 답변 저장 뒤 작업 완료 갱신에 실패를 주입하고 게시 트랜잭션 종료 후 저장 결과를 조회한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 작업 처리.
     */
    @Test
    @DisplayName("작업 완료를 기록하지 못하면 저장한 답변도 롤백하고 작업에 실패를 기록한다")
    void rollsBackReplyWhenCompletionFails() {
        QuestionTarget target = transactionTemplate.execute(status -> saveQuestionAndJob());
        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
        given(generators.generateReply(any(), any())).willReturn(new AiCommentGenerators.Generated<>(
                new CommentContent("생성한 답변"), AiGenerationOrigin.of(AiProvider.OPENAI, "gpt-4.1-mini")));
        doThrow(new DataAccessResourceFailureException("작업 완료 기록 실패"))
                .when(jobRepository).succeed(anyLong(), anyLong(), any(), any());

        processor.process(work);

        assertThat(comments.findVisibleCommentsByClubIdAndSentenceIdWithAi(
                target.writerId(), target.clubId(), target.sentenceId()))
                .extracting(Comment::getId)
                .containsExactly(target.questionId());
        AiReplyJob result = jobRepository.findById(work.id()).orElseThrow();
        assertThat(result.getStatus()).isEqualTo(FAILED);
        assertThat(result.getReplyCommentId()).isNull();
        verify(analyticsTracker, never()).trackForClub(eq(target.clubId()), any());
    }

    @Test
    @DisplayName("답변 게시가 커밋되면 모임 단위 게시 이벤트를 전송한다")
    void tracksReplyPublicationAfterCommit() {
        QuestionTarget target = transactionTemplate.execute(status -> saveQuestionAndJob());
        AiReplyJobs.Work work = jobs.claimPendingJob().orElseThrow();
        given(generators.generateReply(any(), any())).willReturn(new AiCommentGenerators.Generated<>(
                new CommentContent("생성한 답변"), AiGenerationOrigin.of(AiProvider.OPENAI, "gpt-4.1-mini")));

        processor.process(work);

        AiReplyJob result = jobRepository.findById(work.id()).orElseThrow();
        assertThat(result.getReplyCommentId()).isNotNull();
        verify(analyticsTracker).trackForClub(target.clubId(), AnalyticsEvent.aiReplyPublished(
                target.clubId(), target.sentenceId(), result.getReplyCommentId(), target.personaId(),
                target.participantId(), target.questionId()));
    }

    private QuestionTarget saveQuestionAndJob() {
        var book = new Book(new BookTitle("답변을 게시할 책"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("답변을 남길 문장")));
        entityManager.persist(passage);
        var writer = new Member(new Nickname("질문 작성자"));
        entityManager.persist(writer);
        var club = new Club(new ClubName("독서 모임"), book, new JoinCode("AIPUB1"));
        entityManager.persist(club);
        var membership = new ClubMember(writer, club);
        entityManager.persist(membership);
        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "친절하게 답한다");
        entityManager.persist(persona);
        var participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        Comment question = Comment.question(membership, passage.getSentences().getFirst(),
                new CommentContent("이 문장은 어떤 의미인가요?"), participant);
        entityManager.persist(question);
        jobs.enqueue(club.getId(), question.getId(), writer.getId(), participant.getId());

        return new QuestionTarget(writer.getId(), club.getId(), passage.getSentences().getFirst().getId(),
                question.getId(), persona.getId(), participant.getId());
    }

    private record QuestionTarget(Long writerId, Long clubId, Long sentenceId, Long questionId,
                                  Long personaId, Long participantId) {
    }
}
