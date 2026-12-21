package yeobaek.backend.comment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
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
import yeobaek.backend.comment.domain.CommentView;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.repository.CommentViewRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;

// 실제 질문 작성 트랜잭션이 롤백된 뒤 별도 조회로 저장 결과를 확인한다.
class AiQuestionTransactionTest extends DatabaseCleaningIntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private TransactionTemplate transactionTemplate;
    @Autowired
    private CommentService commentService;
    @Autowired
    private CommentRepository comments;
    @Autowired
    private AiReplyJobRepository jobs;
    @MockitoSpyBean
    private CommentViewRepository commentViews;

    /**
     * 목적: 접수 중 실패하면 질문과 답변 작업이 모두 남지 않아야 한다.
     * 방법: 질문과 작업 등록 뒤 읽음 저장에서 예외를 일으키고 실제 롤백 결과를 조회한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 질문 접수.
     */
    @Test
    @DisplayName("답변 작업을 등록한 뒤 접수에 실패하면 질문과 작업을 함께 롤백한다")
    void rollsBackQuestionAndJobTogether() {
        QuestionTarget target = transactionTemplate.execute(status -> saveQuestionTarget());
        var failure = new IllegalStateException("질문 읽음 기록 저장 실패");
        doThrow(failure).when(commentViews).save(any(CommentView.class));

        assertThatThrownBy(() -> commentService.createV2(target.memberId(), target.clubId(), target.sentenceId(),
                new CommentContent("이 문장은 어떤 의미인가요?"), target.aiParticipantId())).isSameAs(failure);

        assertThat(comments.findVisibleCommentsByClubIdAndSentenceId(target.memberId(), target.clubId(),
                target.sentenceId())).isEmpty();
        assertThat(jobs.findAll()).noneMatch(job -> job.getClubId().equals(target.clubId()));
    }

    private QuestionTarget saveQuestionTarget() {
        var book = new Book(new BookTitle("질문을 남길 책"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문을 남길 문장")));
        entityManager.persist(passage);

        var writer = new Member(new Nickname("질문 작성자"));
        entityManager.persist(writer);
        var club = new Club(new ClubName("독서 모임"), book, new JoinCode("AITX01"));
        entityManager.persist(club);
        entityManager.persist(new ClubMember(writer, club));

        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "친절하게 답한다");
        entityManager.persist(persona);
        var participant = new AiParticipant(club, persona);
        entityManager.persist(participant);

        return new QuestionTarget(writer.getId(), club.getId(), passage.getSentences().getFirst().getId(),
                participant.getId());
    }

    private record QuestionTarget(Long memberId, Long clubId, Long sentenceId, Long aiParticipantId) {
    }
}
