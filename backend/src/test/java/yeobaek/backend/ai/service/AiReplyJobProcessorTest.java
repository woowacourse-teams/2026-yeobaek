package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.SimpleTransactionStatus;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.book.domain.Author;
import yeobaek.backend.book.domain.AuthorBook;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.AuthorName;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.service.CommentService;

@ExtendWith(MockitoExtension.class)
class AiReplyJobProcessorTest {

    private static final long JOB_ID = 3L;
    private static final long AI_PARTICIPANT_ID = 4L;
    private static final long QUESTION_COMMENT_ID = 5L;
    private static final long REPLY_COMMENT_ID = 6L;
    private static final long BOOK_ID = 20L;
    private static final int PREVIOUS_PASSAGE_SEQUENCE = 1;
    private static final int QUESTION_PASSAGE_SEQUENCE = 2;
    private static final int NEXT_PASSAGE_SEQUENCE = 3;

    @Mock
    private AiParticipantRepository participants;
    @Mock
    private CommentRepository comments;
    @Mock
    private PassageRepository passages;
    @Mock
    private AuthorBookRepository authors;
    @Mock
    private AiReplyJobs jobs;
    @Mock
    private OpenAiReplyClient client;
    @Mock
    private CommentService commentService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @InjectMocks
    private AiReplyJobProcessor processor;

    @BeforeEach
    void setUp() {
        given(transactionManager.getTransaction(any())).willAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Nested
    @DisplayName("답변 문맥 준비")
    class ReplyContext {

        @BeforeEach
        void setUpContext(@Mock Club club, @Mock Comment question, @Mock Comment reply) {
            var book = new Book(new BookTitle("문맥을 읽는 책"), null, null, 3, null, null, null, null, null);
            ReflectionTestUtils.setField(book, "id", BOOK_ID);
            var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
            Passage previous = passage(chapter, PREVIOUS_PASSAGE_SEQUENCE, "앞 문단");
            Passage current = passage(chapter, QUESTION_PASSAGE_SEQUENCE, "질문 대상 문장");
            Passage next = passage(chapter, NEXT_PASSAGE_SEQUENCE, "뒤 문단");
            Sentence sentence = current.getSentences().getFirst();
            var participant = new AiParticipant(club, new AiPersona("독서 친구", "profile-key", "따뜻한 말투로 답한다"));

            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
            given(question.getSentence()).willReturn(sentence);
            given(question.getContent()).willReturn("이 문장은 어떤 의미인가요?");
            given(passages.findRangeByBookId(BOOK_ID, PREVIOUS_PASSAGE_SEQUENCE, NEXT_PASSAGE_SEQUENCE))
                    .willReturn(List.of(previous, current, next));
            given(authors.findAllWithAuthorByBookIdIn(List.of(BOOK_ID)))
                    .willReturn(List.of(new AuthorBook(new Author(new AuthorName("테스트 작가")), book)));
            var answer = new CommentContent("함께 생각해 봅시다.");
            given(client.generate(any())).willReturn(answer);
            given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(jobs.lockProcessing(JOB_ID)).willReturn(true);
            given(comments.findByIdForUpdate(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
            given(commentService.publishAiReply(question, participant, answer)).willReturn(reply);
            given(reply.getId()).willReturn(REPLY_COMMENT_ID);
        }

        @Test
        @DisplayName("질문 문단과 앞뒤 한 문단을 같은 책에서 조회해 순서대로 전달한다")
        void loadsQuestionAndAdjacentPassagesInBookOrder() {
            AiReplyPrompt prompt = processAndCapturePrompt();

            verify(passages).findRangeByBookId(BOOK_ID, PREVIOUS_PASSAGE_SEQUENCE, NEXT_PASSAGE_SEQUENCE);
            assertThat(prompt.paragraphs()).containsExactly("앞 문단", "질문 대상 문장", "뒤 문단");
        }

        @Test
        @DisplayName("도서 정보와 질문 및 페르소나 지침을 프롬프트에 전달한다")
        void passesBookQuestionAndPersonaInformation() {
            AiReplyPrompt prompt = processAndCapturePrompt();

            assertThat(prompt)
                    .extracting(AiReplyPrompt::bookTitle, AiReplyPrompt::authors,
                            AiReplyPrompt::targetSentence, AiReplyPrompt::question, AiReplyPrompt::personaInstructions)
                    .containsExactly("문맥을 읽는 책", List.of("테스트 작가"), "질문 대상 문장",
                            "이 문장은 어떤 의미인가요?", "따뜻한 말투로 답한다");
        }

        private AiReplyPrompt processAndCapturePrompt() {
            processor.process(new AiReplyJobs.Work(JOB_ID, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID));

            ArgumentCaptor<AiReplyPrompt> prompt = ArgumentCaptor.forClass(AiReplyPrompt.class);
            verify(client).generate(prompt.capture());
            return prompt.getValue();
        }
    }

    @Nested
    @DisplayName("답변 생성 취소")
    class Cancellation {

        @Test
        @DisplayName("질문이 삭제되면 AI를 호출하지 않고 작업을 취소한다")
        void cancelsJobWhenQuestionWasDeleted(@Mock AiParticipant participant) {
            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.empty());

            processor.process(new AiReplyJobs.Work(JOB_ID, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID));

            verify(jobs).cancel(JOB_ID);
            verifyNoInteractions(client, commentService);
        }

        @Test
        @DisplayName("AI가 추방되면 AI를 호출하지 않고 작업을 취소한다")
        void cancelsJobWhenParticipantWasExpelled(@Mock Comment question) {
            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));

            processor.process(new AiReplyJobs.Work(JOB_ID, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID));

            verify(jobs).cancel(JOB_ID);
            verifyNoInteractions(client, commentService);
        }
    }

    private Passage passage(Chapter chapter, int sequence, String text) {
        return new Passage(chapter, sequence, List.of(new SentenceContent(text)));
    }
}
