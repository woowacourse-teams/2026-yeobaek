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
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.Mock;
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

    @Test
    @DisplayName("답변 문맥은 도서 정보, 질문 대상 문장, 앞뒤 문단을 포함한다")
    void preparesBookAndAdjacentPassagesForTheQuestion(@Mock Club club, @Mock Comment question, @Mock Comment reply) {
        var book = new Book(new BookTitle("문맥을 읽는 책"), null, null, 3, null, null, null, null, null);
        ReflectionTestUtils.setField(book, "id", 20L);
        var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
        Passage previous = passage(chapter, 1, "앞 문단");
        Passage current = passage(chapter, 2, "질문 대상 문장");
        Passage next = passage(chapter, 3, "뒤 문단");
        Sentence sentence = current.getSentences().getFirst();
        var participant = new AiParticipant(club, new AiPersona("독서 친구", "profile-key", "따뜻한 말투로 답한다"));

        given(participants.findParticipantById(4L)).willReturn(Optional.of(participant));
        given(comments.findById(5L)).willReturn(Optional.of(question));
        given(question.getSentence()).willReturn(sentence);
        given(question.getContent()).willReturn("이 문장은 어떤 의미인가요?");
        given(passages.findRangeByBookId(20L, 1, 3)).willReturn(List.of(previous, current, next));
        given(authors.findAllWithAuthorByBookIdIn(List.of(20L)))
                .willReturn(List.of(new AuthorBook(new Author(new AuthorName("테스트 작가")), book)));
        var answer = new CommentContent("함께 생각해 봅시다.");
        given(client.generate(any())).willReturn(answer);
        given(participants.findParticipantByIdForUpdate(4L)).willReturn(Optional.of(participant));
        given(jobs.lockProcessing(3L)).willReturn(true);
        given(comments.findByIdForUpdate(5L)).willReturn(Optional.of(question));
        given(commentService.publishAiReply(question, participant, answer))
                .willReturn(reply);
        given(reply.getId()).willReturn(6L);

        processor.process(new AiReplyJobs.Work(3L, 5L, 4L));

        ArgumentCaptor<AiReplyPrompt> prompt = ArgumentCaptor.forClass(AiReplyPrompt.class);
        verify(client).generate(prompt.capture());
        assertThat(prompt.getValue())
                .extracting(AiReplyPrompt::bookTitle, AiReplyPrompt::authors,
                        AiReplyPrompt::targetSentence, AiReplyPrompt::question)
                .containsExactly("문맥을 읽는 책", List.of("테스트 작가"), "질문 대상 문장", "이 문장은 어떤 의미인가요?");
        assertThat(prompt.getValue().paragraphs()).containsExactly("앞 문단", "질문 대상 문장", "뒤 문단");
        assertThat(prompt.getValue().personaInstructions()).isEqualTo("따뜻한 말투로 답한다");
    }

    @Test
    @DisplayName("질문이 삭제되면 AI를 호출하지 않고 작업을 취소한다")
    void cancelsJobWhenQuestionWasDeleted(@Mock AiParticipant participant) {
        given(participants.findParticipantById(4L)).willReturn(Optional.of(participant));
        given(comments.findById(5L)).willReturn(Optional.empty());

        processor.process(new AiReplyJobs.Work(3L, 5L, 4L));

        verify(jobs).cancel(3L);
        verifyNoInteractions(client, commentService);
    }

    @Test
    @DisplayName("AI가 추방되면 AI를 호출하지 않고 작업을 취소한다")
    void cancelsJobWhenParticipantWasExpelled(@Mock Comment question) {
        given(participants.findParticipantById(4L)).willReturn(Optional.empty());
        given(comments.findById(5L)).willReturn(Optional.of(question));

        processor.process(new AiReplyJobs.Work(3L, 5L, 4L));

        verify(jobs).cancel(3L);
        verifyNoInteractions(client, commentService);
    }

    private Passage passage(Chapter chapter, int sequence, String text) {
        return new Passage(chapter, sequence, List.of(new SentenceContent(text)));
    }
}
