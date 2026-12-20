package yeobaek.backend.comment.repository;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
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
import yeobaek.backend.comment.domain.CommentLike;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.IntegrationTest;

class AiCommentRepositoryTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private CommentRepository commentRepository;
    @Autowired
    private CommentLikeRepository commentLikeRepository;

    private Member member;
    private Club club;
    private AiParticipant participant;
    private Comment question;
    private Comment reply;

    @BeforeEach
    void setUp() {
        var book = new Book(new BookTitle("AI 댓글 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문 대상 문장")));
        entityManager.persist(passage);
        member = new Member(new Nickname("질문자"));
        entityManager.persist(member);
        club = new Club(new ClubName("모임"), book, new JoinCode("AI1234"));
        entityManager.persist(club);
        var membership = new ClubMember(member, club);
        entityManager.persist(membership);
        var persona = new AiPersona("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "질문하며 답한다");
        entityManager.persist(persona);
        participant = new AiParticipant(club, persona);
        entityManager.persist(participant);

        question = Comment.question(membership, passage.getSentences().getFirst(), new CommentContent("왜일까요?"),
                participant);
        entityManager.persist(question);
        reply = Comment.aiReply(question, participant, new CommentContent("함께 생각해 봅시다."));
        entityManager.persist(reply);
    }

    @Test
    @DisplayName("기존 댓글 목록은 AI 답변을 제외하고 회원 댓글만 반환한다")
    void legacyCommentsExcludeAiReplies() {
        entityManager.flush();
        entityManager.clear();

        List<Comment> comments = commentRepository.findVisibleCommentsByClubIdAndSentenceId(
                member.getId(), club.getId(), question.getSentenceId());

        assertThat(comments).extracting(Comment::getId).containsExactly(question.getId());
    }

    @Test
    @DisplayName("기존 미확인 댓글 수는 AI 답변을 제외한다")
    void legacyUnreadCountExcludesAiReplies() {
        entityManager.flush();
        entityManager.clear();

        assertThat(commentRepository.countNewVisibleCommentsWithinProgress(member.getId(), club.getId(), 1))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("기존 댓글 문장 집계는 AI 답변을 제외한다")
    void legacySentenceRowsExcludeAiReplies() {
        entityManager.flush();
        entityManager.clear();

        assertThat(commentRepository.findAllVisibleSentenceRowsByMemberIdAndClubId(member.getId(), club.getId()))
                .extracting(CommentSentenceRow::commentId)
                .containsExactly(question.getId());
    }

    @Test
    @DisplayName("v3 댓글 문장 집계는 AI 답변을 포함한다")
    void sentenceRowsWithAiIncludeAiReplies() {
        entityManager.flush();
        entityManager.clear();

        assertThat(commentRepository.findAllVisibleSentenceRowsByMemberIdAndClubIdWithAi(member.getId(), club.getId()))
                .extracting(CommentSentenceRow::commentId)
                .containsExactlyInAnyOrder(question.getId(), reply.getId());
    }

    @Test
    @DisplayName("기존 본문의 댓글 수는 AI 답변을 제외한다")
    void legacyPassageCountExcludesAiReplies() {
        entityManager.flush();
        entityManager.clear();

        assertThat(commentRepository.countVisibleByMemberIdAndClubIdAndSentenceIdIn(
                member.getId(), club.getId(), List.of(question.getSentenceId())).getFirst().getCommentCount())
                .isEqualTo(1);
    }

    @Test
    @DisplayName("추방 후 보존한 AI 댓글도 작성 순서대로 조회한다")
    void listsRetainedAiReplyAfterExpulsion() {
        expelParticipant();

        List<Comment> comments = commentRepository.findVisibleCommentsByClubIdAndSentenceIdWithAi(
                member.getId(), club.getId(), question.getSentenceId());

        assertThat(comments).extracting(Comment::getId).containsExactly(question.getId(), reply.getId());
        assertThat(comments.getLast().getAiParticipant().getPersona().getName()).isEqualTo("소크라테스");
    }

    @Test
    @DisplayName("추방 후 보존한 AI 댓글도 새 댓글 수에 포함한다")
    void countsRetainedAiReplyAsNewComment() {
        expelParticipant();

        assertThat(commentRepository.countNewVisibleCommentsWithinProgressWithAi(member.getId(), club.getId(), 1))
                .isEqualTo(2);
    }

    @Test
    @DisplayName("추방 후 보존한 AI 댓글도 문장의 댓글 수에 포함한다")
    void countsRetainedAiReplyInSentence() {
        expelParticipant();

        assertThat(commentRepository.countVisibleCommentsByMemberIdAndClubIdAndSentenceIdInWithAi(
                member.getId(), club.getId(), List.of(question.getSentenceId())).getFirst().getCommentCount())
                .isEqualTo(2);
    }

    @Test
    @DisplayName("회원 댓글과 AI 댓글의 좋아요 수와 조회 회원의 좋아요 여부를 각각 집계한다")
    void summarizesLikesForMemberAndAiComments() {
        var otherMember = new Member(new Nickname("다른 독자"));
        entityManager.persist(otherMember);
        entityManager.persist(new CommentLike(member, question));
        entityManager.persist(new CommentLike(otherMember, question));
        entityManager.persist(new CommentLike(otherMember, reply));
        entityManager.flush();
        entityManager.clear();

        List<CommentLikeSummary> summaries = commentLikeRepository.findSummariesByCommentIds(
                member.getId(), List.of(question.getId(), reply.getId()));

        assertThat(summaries).containsExactlyInAnyOrder(
                new CommentLikeSummary(question.getId(), 2, true),
                new CommentLikeSummary(reply.getId(), 1, false));
    }

    private void expelParticipant() {
        participant.expel();
        entityManager.flush();
        entityManager.clear();
    }
}
