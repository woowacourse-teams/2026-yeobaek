package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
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
import org.springframework.web.client.RestClientException;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.book.domain.Author;
import yeobaek.backend.book.domain.AuthorBook;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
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
    private static final AiReplyJobs.Work WORK =
            new AiReplyJobs.Work(JOB_ID, QUESTION_COMMENT_ID, AI_PARTICIPANT_ID);
    private static final CommentContent ANSWER = new CommentContent("함께 생각해 봅시다.");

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
    void setUpTransaction() {
        given(transactionManager.getTransaction(any())).willAnswer(invocation -> new SimpleTransactionStatus());
    }

    @Nested
    @DisplayName("답변 대상 확인")
    class Answerability {

        @Test
        @DisplayName("질문이 삭제됐으면 외부 AI 호출 없이 작업을 취소한다")
        void cancelsWhenQuestionWasDeleted(@Mock AiParticipant participant) {
            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.empty());

            processor.process(WORK);

            verify(jobs).cancel(JOB_ID);
            verifyNoInteractions(client, commentService);
        }

        @Test
        @DisplayName("AI가 추방됐으면 외부 AI 호출 없이 작업을 취소한다")
        void cancelsWhenParticipantWasExpelled(@Mock Comment question) {
            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));

            processor.process(WORK);

            verify(jobs).cancel(JOB_ID);
            verifyNoInteractions(client, commentService);
        }
    }

    @Nested
    @DisplayName("답변 생성")
    class Generation {

        @Mock
        private Comment question;
        private AiParticipant participant;

        @BeforeEach
        void setUpQuestion(@Mock Club club) {
            var book = new Book(new BookTitle("문맥을 읽는 책"), null, null, 3, null, null, null, null, null);
            ReflectionTestUtils.setField(book, "id", BOOK_ID);
            var chapter = new Chapter(book, new ChapterTitle("첫 장"), 1);
            Passage previous = passage(chapter, PREVIOUS_PASSAGE_SEQUENCE, "앞 문단");
            Passage current = passage(chapter, QUESTION_PASSAGE_SEQUENCE, "질문 대상 문장");
            Passage next = passage(chapter, NEXT_PASSAGE_SEQUENCE, "뒤 문단");
            participant = new AiParticipant(club, new AiPersona("독서 친구", "profile-key", "따뜻한 말투로 답한다"));

            given(participants.findParticipantById(AI_PARTICIPANT_ID)).willReturn(Optional.of(participant));
            given(comments.findById(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
            given(question.getSentence()).willReturn(current.getSentences().getFirst());
            given(question.getContent()).willReturn("이 문장은 어떤 의미인가요?");
            given(passages.findRangeByBookId(BOOK_ID, PREVIOUS_PASSAGE_SEQUENCE, NEXT_PASSAGE_SEQUENCE))
                    .willReturn(List.of(previous, current, next));
            given(authors.findAllWithAuthorByBookIdIn(List.of(BOOK_ID)))
                    .willReturn(List.of(new AuthorBook(new Author(new AuthorName("테스트 작가")), book)));
        }

        @Nested
        @DisplayName("모델에 제공할 문맥")
        class PromptContext {

            @Test
            @DisplayName("질문 문단과 앞뒤 한 문단을 같은 책에서 조회해 순서대로 전달한다")
            void providesQuestionAndAdjacentPassages() {
                AiReplyPrompt prompt = generateAndCapturePrompt();

                verify(passages).findRangeByBookId(BOOK_ID, PREVIOUS_PASSAGE_SEQUENCE, NEXT_PASSAGE_SEQUENCE);
                assertThat(prompt.paragraphs()).containsExactly("앞 문단", "질문 대상 문장", "뒤 문단");
            }

            @Test
            @DisplayName("도서 정보와 질문 및 페르소나 지침을 전달한다")
            void providesBookQuestionAndPersona() {
                AiReplyPrompt prompt = generateAndCapturePrompt();

                assertThat(prompt)
                        .extracting(AiReplyPrompt::bookTitle, AiReplyPrompt::authors, AiReplyPrompt::targetSentence,
                                AiReplyPrompt::question, AiReplyPrompt::personaInstructions)
                        .containsExactly("문맥을 읽는 책", List.of("테스트 작가"), "질문 대상 문장",
                                "이 문장은 어떤 의미인가요?", "따뜻한 말투로 답한다");
            }

            private AiReplyPrompt generateAndCapturePrompt() {
                given(client.generate(any())).willReturn(ANSWER);

                processor.process(WORK);

                ArgumentCaptor<AiReplyPrompt> prompt = ArgumentCaptor.forClass(AiReplyPrompt.class);
                verify(client).generate(prompt.capture());
                return prompt.getValue();
            }
        }

        @Test
        @DisplayName("외부 AI가 실패하면 답변을 게시하지 않고 실패를 기록한다")
        void recordsProviderFailure() {
            given(client.generate(any())).willThrow(new RestClientException("외부 AI 호출 실패"));

            processor.process(WORK);

            verify(jobs).fail(JOB_ID);
            verifyNoInteractions(commentService);
        }

        @Nested
        @DisplayName("생성 결과 게시")
        class Publication {

            @BeforeEach
            void generateAnswer() {
                given(client.generate(any())).willReturn(ANSWER);
            }

            @Test
            @DisplayName("게시 가능한 작업은 생성한 답변과 완료 상태를 기록한다")
            void publishesAnswerAndRecordsSuccess(@Mock Comment reply) {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockProcessing(JOB_ID)).willReturn(true);
                given(comments.findByIdForUpdate(QUESTION_COMMENT_ID)).willReturn(Optional.of(question));
                given(commentService.publishAiReply(question, participant, ANSWER)).willReturn(reply);
                given(reply.getId()).willReturn(REPLY_COMMENT_ID);

                processor.process(WORK);

                verify(commentService).publishAiReply(question, participant, ANSWER);
                verify(jobs).succeed(JOB_ID, REPLY_COMMENT_ID);
            }

            /**
             * 목적: 외부 AI 호출 중 취소된 작업의 답변이 게시되는 것을 방지한다.
             * 방법: 생성 응답 뒤 작업이 처리 중이 아니면 댓글 저장과 완료 기록이 생기지 않는지 확인한다.
             * 근거: backend/docs/비기능_요구사항.md의 AI 댓글 답변 게시 중 취소.
             */
            @Test
            @DisplayName("작업이 취소됐으면 생성한 답변을 게시하지 않는다")
            void skipsCancelledWork() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockProcessing(JOB_ID)).willReturn(false);

                processor.process(WORK);

                verifyNoInteractions(commentService);
                verify(jobs, never()).succeed(anyLong(), anyLong());
            }

            @Test
            @DisplayName("생성 중 AI가 추방됐으면 답변 대신 취소를 기록한다")
            void cancelsWhenParticipantWasExpelledDuringGeneration() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID)).willReturn(Optional.empty());
                given(jobs.lockProcessing(JOB_ID)).willReturn(true);

                processor.process(WORK);

                verify(jobs).cancel(JOB_ID);
                verifyNoInteractions(commentService);
            }

            @Test
            @DisplayName("생성 중 질문이 삭제됐으면 답변 대신 취소를 기록한다")
            void cancelsWhenQuestionWasDeletedDuringGeneration() {
                given(participants.findParticipantByIdForUpdate(AI_PARTICIPANT_ID))
                        .willReturn(Optional.of(participant));
                given(jobs.lockProcessing(JOB_ID)).willReturn(true);
                given(comments.findByIdForUpdate(QUESTION_COMMENT_ID)).willReturn(Optional.empty());

                processor.process(WORK);

                verify(jobs).cancel(JOB_ID);
                verifyNoInteractions(commentService);
            }
        }
    }

    private Passage passage(Chapter chapter, int sequence, String text) {
        return new Passage(chapter, sequence, List.of(new SentenceContent(text)));
    }
}
