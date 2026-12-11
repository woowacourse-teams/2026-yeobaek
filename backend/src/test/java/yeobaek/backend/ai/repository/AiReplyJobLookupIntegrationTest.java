package yeobaek.backend.ai.repository;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiReplyJob;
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
import yeobaek.backend.member.domain.MemberBlock;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.IntegrationTest;

class AiReplyJobLookupIntegrationTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiReplyJobRepository jobs;

    private Member writer;
    private Member reader;
    private Club club;
    private Comment question;

    @BeforeEach
    void saveQuestionAndJob() {
        var book = new Book(new BookTitle("답변 조회 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("함께 읽을 문장")));
        entityManager.persist(passage);
        writer = new Member(new Nickname("질문 작성자"));
        reader = new Member(new Nickname("다른 모임 회원"));
        entityManager.persist(writer);
        entityManager.persist(reader);
        club = new Club(new ClubName("함께 읽는 모임"), book, new JoinCode("LOOK01"));
        entityManager.persist(club);
        var membership = new ClubMember(writer, club);
        entityManager.persist(membership);
        entityManager.persist(new ClubMember(reader, club));
        var persona = new AiPersona("독서 친구", "profiles/ai-personas/reader", "함께 생각한다");
        entityManager.persist(persona);
        var participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        question = Comment.question(membership, passage.getSentences().getFirst(), new CommentContent("무슨 뜻인가요?"),
                participant);
        entityManager.persist(question);
        entityManager.persist(new AiReplyJob(club.getId(), question.getId(), writer.getId(), participant.getId()));
    }

    @Test
    @DisplayName("질문 작성자가 아닌 회원도 보이는 질문의 답변 작업을 찾을 수 있다")
    void findsReplyJobForAnotherReader() {
        flushAndClear();

        assertThat(jobs.findReply(club.getId(), question.getId(), reader.getId()))
                .contains(new AiReplyLookup(AiReplyJob.Status.PENDING, null, question.getId()));
    }

    @Test
    @DisplayName("질문 작성자를 차단한 회원에게는 답변 작업을 노출하지 않는다")
    void hidesReplyJobFromReaderWhoBlockedQuestionWriter() {
        entityManager.persist(new MemberBlock(reader, writer));
        flushAndClear();

        assertThat(jobs.findReply(club.getId(), question.getId(), reader.getId())).isEmpty();
    }

    @Test
    @DisplayName("다른 모임 ID로는 질문의 답변 작업을 찾을 수 없다")
    void excludesReplyJobInAnotherClub() {
        var anotherClub = new Club(new ClubName("다른 모임"), club.getBook(), new JoinCode("LOOK02"));
        entityManager.persist(anotherClub);
        flushAndClear();

        assertThat(jobs.findReply(anotherClub.getId(), question.getId(), reader.getId())).isEmpty();
    }

    @Test
    @DisplayName("질문이 삭제되어도 작성자는 남은 작업과 질문의 부재를 확인할 수 있다")
    void findsStoredJobAfterQuestionWasDeleted() {
        entityManager.remove(question);
        flushAndClear();

        assertThat(jobs.findReply(club.getId(), question.getId(), writer.getId()))
                .contains(new AiReplyLookup(AiReplyJob.Status.PENDING, null, null));
    }

    @Test
    @DisplayName("삭제된 다른 회원의 질문에 연결된 작업은 노출하지 않는다")
    void hidesJobForAnotherMembersDeletedQuestion() {
        entityManager.remove(question);
        flushAndClear();

        assertThat(jobs.findReply(club.getId(), question.getId(), reader.getId())).isEmpty();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
