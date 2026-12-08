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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.dto.AiParticipantResponse;
import yeobaek.backend.ai.repository.AiParticipantRepository;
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
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.TestcontainersConfiguration;

@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class AiParticipantPersistenceTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiParticipantService participantService;
    @Autowired
    private AiParticipantRepository participantRepository;
    @Autowired
    private CommentRepository commentRepository;
    @Autowired
    private AiReplyJobs replyJobs;
    @Autowired
    private AiReplyJobRepository replyJobRepository;

    private Member member;
    private Club club;
    private AiParticipant participant;
    private Comment answeredQuestion;
    private Comment pendingQuestion;
    private Comment reply;

    @BeforeEach
    void setUp() {
        var book = new Book(new BookTitle("AI 추방 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        entityManager.persist(chapter);
        var passage = new Passage(chapter, 1, List.of(new SentenceContent("질문할 문장")));
        entityManager.persist(passage);
        member = new Member(new Nickname("모임 회원"));
        entityManager.persist(member);
        club = new Club(new ClubName("독서 모임"), book, new JoinCode("AIOUT1"));
        entityManager.persist(club);
        var membership = new ClubMember(member, club);
        entityManager.persist(membership);
        var persona = new AiPersona("독서 친구", "profiles/ai-personas/image", "함께 생각한다");
        entityManager.persist(persona);
        participant = new AiParticipant(club, persona);
        entityManager.persist(participant);

        answeredQuestion = Comment.question(membership, passage.getSentences().getFirst(), new CommentContent("첫 질문"),
                participant);
        entityManager.persist(answeredQuestion);
        reply = Comment.aiReply(answeredQuestion, participant, new CommentContent("첫 답변"));
        entityManager.persist(reply);
        pendingQuestion = Comment.question(membership, passage.getSentences().getFirst(), new CommentContent("다음 질문"),
                participant);
        entityManager.persist(pendingQuestion);
        entityManager.flush();
        replyJobs.enqueue(club.getId(), pendingQuestion.getId(), member.getId(), participant.getId());
    }

    @Test
    @DisplayName("같은 모임과 페르소나의 활성 참여는 DB 유일 제약으로 중복 저장할 수 없다")
    void duplicateActiveParticipationViolatesUniqueConstraint() {
        var duplicate = new AiParticipant(club, participant.getPersona());

        assertThatThrownBy(() -> participantRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    @DisplayName("추방한 AI는 모임의 참여자로 조회되지 않는다")
    void noLongerFindsExpelledParticipant() {
        expelParticipant(false);

        assertThat(participantRepository.findParticipantsByClubId(club.getId())).isEmpty();
        assertThat(participantRepository.findParticipantById(participant.getId())).isEmpty();
    }

    @ParameterizedTest(name = "AI 댓글 삭제 여부 = {0}")
    @ValueSource(booleans = {false, true})
    @DisplayName("추방할 때 선택에 따라 AI 댓글을 보존하거나 삭제한다")
    void appliesSelectedTreatmentToAiComments(boolean deleteComments) {
        expelParticipant(deleteComments);

        assertThat(commentRepository.existsById(reply.getId())).isEqualTo(!deleteComments);
    }

    @Test
    @DisplayName("AI를 추방하고 답변을 삭제해도 회원 질문은 보존한다")
    void preservesMemberQuestionsWhenExpellingAndDeletingAiComments() {
        expelParticipant(true);

        assertThat(commentRepository.findAllById(List.of(answeredQuestion.getId(), pendingQuestion.getId())))
                .extracting(Comment::getId).containsExactlyInAnyOrder(answeredQuestion.getId(), pendingQuestion.getId());
    }

    @Test
    @DisplayName("AI를 추방하면 해당 AI의 대기 작업을 취소한다")
    void cancelsPendingWorkWhenExpellingParticipant() {
        expelParticipant(false);

        assertThat(storedReplyStatus()).isEqualTo(CANCELLED);
    }

    @Test
    @DisplayName("추방된 페르소나는 같은 모임에 새 참여자로 다시 초대할 수 있다")
    void reinvitesExpelledPersona() {
        Long expelledParticipantId = participant.getId();
        Long personaId = participant.getPersona().getId();
        participantService.expel(member.getId(), club.getId(), expelledParticipantId, false);
        entityManager.flush();
        entityManager.clear();

        AiParticipantResponse invitation = participantService.invite(member.getId(), club.getId(), personaId);

        assertThat(invitation.aiParticipantId()).isNotEqualTo(expelledParticipantId);
        assertThat(participantRepository.findParticipantsByClubId(club.getId()))
                .extracting(AiParticipant::getId)
                .containsExactly(invitation.aiParticipantId());
    }

    @Test
    @DisplayName("선점한 작업이 취소되면 워커의 후속 실패 처리도 취소 상태를 유지한다")
    void keepsCancelledStateWhenWorkerFailsAfterCancellation() {
        AiReplyJobs.Work claimedJob = replyJobs.claimPendingJob().orElseThrow();

        assertThat(claimedJob.questionCommentId()).isEqualTo(pendingQuestion.getId());
        assertThat(storedReplyStatus()).isEqualTo(PROCESSING);

        participantService.expel(member.getId(), club.getId(), participant.getId(), false);
        replyJobs.fail(claimedJob.id());

        assertThat(storedReplyStatus()).isEqualTo(CANCELLED);
    }

    @Test
    @DisplayName("질문 댓글이 삭제되면 남아 있는 작업과 질문의 부재를 함께 조회한다")
    void findsStoredJobWithoutDeletedQuestion() {
        commentRepository.delete(pendingQuestion);
        entityManager.flush();

        AiReplyLookup replyState = replyJobRepository.findReply(club.getId(), pendingQuestion.getId(), member.getId())
                .orElseThrow();

        assertThat(replyState.existingQuestionId()).isNull();
        assertThat(replyState.status()).isEqualTo(PENDING);
    }

    private AiReplyJob.Status storedReplyStatus() {
        return replyJobRepository.findReply(club.getId(), pendingQuestion.getId(), member.getId()).orElseThrow().status();
    }

    private void expelParticipant(boolean deleteComments) {
        participantService.expel(member.getId(), club.getId(), participant.getId(), deleteComments);
        entityManager.flush();
        entityManager.clear();
    }
}
