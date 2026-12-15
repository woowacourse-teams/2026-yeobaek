package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.CANCELLED;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.PENDING;
import static yeobaek.backend.ai.domain.AiReplyJob.Status.PROCESSING;

import jakarta.persistence.EntityManager;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.dto.AiParticipantResponse;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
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

class AiParticipantPersistenceTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiParticipantService participantService;
    @Autowired
    private AiParticipantRepository participantRepository;
    @Autowired
    private CommentRepository comments;
    @Autowired
    private AiReplyJobs jobs;
    @Autowired
    private AiReplyJobRepository jobRepository;

    private Book book;
    private Member member;
    private Club club;
    private ClubMember membership;
    private AiParticipant participant;

    @BeforeEach
    void setUp() {
        book = new Book(new BookTitle("AI와 읽는 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        member = new Member(new Nickname("모임 회원"));
        entityManager.persist(member);
        club = new Club(new ClubName("독서 모임"), book, new JoinCode("AIOUT1"));
        entityManager.persist(club);
        membership = new ClubMember(member, club);
        entityManager.persist(membership);
        participant = persistParticipant("독서 친구");
    }

    @Nested
    @DisplayName("모임 참여")
    class Participation {

        @Test
        @DisplayName("같은 모임과 페르소나의 참여자는 추방 여부와 관계없이 한 건만 저장할 수 있다")
        void rejectsSecondParticipantOfSamePersona() {
            expel(false);
            var duplicate = new AiParticipant(club, participant.getPersona());

            assertThatThrownBy(() -> participantRepository.saveAndFlush(duplicate))
                    .isInstanceOf(DataIntegrityViolationException.class);
        }

        @Test
        @DisplayName("추방한 AI는 목록과 질문 대상 조회에서 제외된다")
        void noLongerFindsExpelledParticipant() {
            expel(false);

            assertThat(participantService.findParticipants(member.getId(), club.getId())).isEmpty();
            assertThat(participantRepository.findParticipantById(participant.getId())).isEmpty();
        }

        @Test
        @DisplayName("추방된 페르소나를 다시 초대하면 이전 참여자로 복원되어 남긴 댓글도 이어진다")
        void restoresExpelledParticipantOnReinvitation() {
            Long expelledParticipantId = participant.getId();
            Long personaId = participant.getPersona().getId();
            Comment reply = saveReply(saveQuestion(sentence(), participant), participant);
            expel(false);

            AiParticipantResponse invitation = participantService.invite(member.getId(), club.getId(), personaId);
            flushAndClear();

            assertThat(invitation.aiParticipantId()).isEqualTo(expelledParticipantId);
            assertThat(participantService.findParticipants(member.getId(), club.getId()))
                    .extracting(AiParticipantResponse::aiParticipantId)
                    .containsExactly(expelledParticipantId);
            assertThat(comments.findById(reply.getId())).get()
                    .extracting(comment -> comment.getAiParticipant().getId())
                    .isEqualTo(expelledParticipantId);
            assertThat(entityManager.createQuery(
                            "select count(a) from AiParticipant a where a.club.id = :clubId", Long.class)
                    .setParameter("clubId", club.getId()).getSingleResult()).isOne();
        }
    }

    @Nested
    @DisplayName("추방으로 인한 댓글·작업 처리")
    class Expulsion {

        @Test
        @DisplayName("댓글을 보존하도록 요청하면 추방된 AI의 답변은 남는다")
        void retainsReplyWhenRequested() {
            Comment question = saveQuestion(sentence(), participant);
            Comment reply = saveReply(question, participant);

            expel(false);

            assertThat(comments.existsById(reply.getId())).isTrue();
        }

        @Test
        @DisplayName("댓글을 삭제하도록 요청하면 추방된 AI가 작성한 댓글만 삭제한다")
        void deletesOnlyRepliesWrittenByExpelledParticipant() {
            Sentence sentence = sentence();
            Comment question = saveQuestion(sentence, participant);
            Comment removed = saveReply(question, participant);
            AiParticipant otherParticipant = persistParticipant("다른 독서 친구");
            Comment otherQuestion = saveQuestion(sentence, otherParticipant);
            Comment otherReply = saveReply(otherQuestion, otherParticipant);
            List<Long> commentIds = List.of(question.getId(), removed.getId(), otherQuestion.getId(), otherReply.getId());

            expel(true);

            assertThat(comments.findAllById(commentIds)).extracting(Comment::getId)
                    .containsExactlyInAnyOrder(question.getId(), otherQuestion.getId(), otherReply.getId());
        }

        /**
         * 목적: AI를 추방하면 그 AI의 미완료 답변 작업을 취소하고 다른 AI의 작업은 계속 처리한다.
         * 방법: 같은 모임의 두 AI에 작업을 등록한 뒤 한 AI를 추방하고 각 작업 상태를 다시 읽는다.
         * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 게시 중 취소.
         */
        @ParameterizedTest(name = "추방되는 AI의 기존 작업 상태 = {0}")
        @EnumSource(value = AiReplyJob.Status.class, names = {"PENDING", "PROCESSING"})
        @DisplayName("추방한 AI의 대기·처리 중 작업만 취소한다")
        void cancelsOnlyUnfinishedWorkForExpelledParticipant(AiReplyJob.Status status) {
            Sentence sentence = sentence();
            Comment question = saveQuestion(sentence, participant);
            jobs.enqueue(club.getId(), question.getId(), member.getId(), participant.getId());
            if (status == PROCESSING) {
                jobs.claimPendingJob().orElseThrow();
            }
            AiParticipant otherParticipant = persistParticipant("다른 독서 친구");
            Comment otherQuestion = saveQuestion(sentence, otherParticipant);
            jobs.enqueue(club.getId(), otherQuestion.getId(), member.getId(), otherParticipant.getId());

            expel(false);

            assertThat(storedStatus(question)).isEqualTo(CANCELLED);
            assertThat(storedStatus(otherQuestion)).isEqualTo(PENDING);
        }
    }

    private AiParticipant persistParticipant(String name) {
        var persona = new AiPersona(name, "book-covers/ai-personas/image", "함께 생각한다");
        entityManager.persist(persona);
        var ai = new AiParticipant(club, persona);
        entityManager.persist(ai);
        return ai;
    }

    private Sentence sentence() {
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문할 문장")));
        entityManager.persist(passage);
        return passage.getSentences().getFirst();
    }

    private Comment saveQuestion(Sentence sentence, AiParticipant ai) {
        var question = Comment.question(membership, sentence, new CommentContent("어떤 의미인가요?"), ai);
        entityManager.persist(question);
        return question;
    }

    private Comment saveReply(Comment question, AiParticipant ai) {
        var reply = Comment.aiReply(question, ai, new CommentContent("함께 생각해 봐요."));
        entityManager.persist(reply);
        return reply;
    }

    private AiReplyJob.Status storedStatus(Comment question) {
        return jobRepository.findReply(club.getId(), question.getId(), member.getId()).orElseThrow().status();
    }

    private void expel(boolean deleteComments) {
        participantService.expel(member.getId(), club.getId(), participant.getId(), deleteComments);
        flushAndClear();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
