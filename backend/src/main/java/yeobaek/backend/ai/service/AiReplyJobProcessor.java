package yeobaek.backend.ai.service;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClientException;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.repository.AiParticipantRepository;
import yeobaek.backend.ai.service.AiReplyJobs.Work;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.service.CommentService;

@Service
@RequiredArgsConstructor
@Slf4j
public class AiReplyJobProcessor {

    private final AiReplyJobs jobs;
    private final AiParticipantRepository participants;
    private final CommentRepository comments;
    private final PassageRepository passages;
    private final AuthorBookRepository authors;
    private final CommentService commentService;
    private final OpenAiReplyClient client;
    private final PlatformTransactionManager transactionManager;

    public void process(AiReplyJobs.Work work) {
        try {
            preparePrompt(work).ifPresentOrElse(prompt -> {
                CommentContent answer = client.generate(prompt);
                new TransactionTemplate(transactionManager)
                        .executeWithoutResult(status -> publish(work, answer));
            }, () -> jobs.cancel(work.id()));
        } catch (DataAccessException | TransactionException | RestClientException
                 | IllegalArgumentException | IllegalStateException exception) {
            log.atWarn().addKeyValue("aiReplyJobId", work.id())
                    .addKeyValue("errorType", exception.getClass().getSimpleName())
                    .log("AI 댓글 생성 작업에 실패했습니다.");
            jobs.fail(work.id());
        }
    }

    private Optional<AiReplyPrompt> preparePrompt(Work work) {
        var transaction = new TransactionTemplate(transactionManager);
        transaction.setReadOnly(true);

        return transaction.execute(status ->
                findAnswerableQuestion(work).map(source -> buildPrompt(source.participant(), source.question())));
    }

    private Optional<AnswerableQuestion> findAnswerableQuestion(AiReplyJobs.Work work) {
        Optional<AiParticipant> participant = participants.findParticipantById(work.aiParticipantId());
        Optional<Comment> question = comments.findById(work.questionCommentId());

        return participant.flatMap(ai -> question.map(comment -> new AnswerableQuestion(comment, ai)));
    }

    private AiReplyPrompt buildPrompt(AiParticipant participant, Comment question) {
        Sentence sentence = question.getSentence();
        Passage passage = sentence.getPassage();
        Book book = passage.getChapter().getBook();
        int sequence = passage.getSequence().value();

        List<String> authorNames = authors.findAllWithAuthorByBookIdIn(List.of(book.getId())).stream()
                .map(link -> link.getAuthor().getName().value())
                .sorted()
                .toList();
        List<String> paragraphs = passages.findRangeByBookId(book.getId(), sequence - 1, sequence + 1).stream()
                .map(this::passageText)
                .toList();

        return new AiReplyPrompt(
                participant.getPersona().getInstructions(),
                book.getTitle().value(),
                authorNames,
                sentence.getContent(),
                paragraphs,
                question.getContent()
        );
    }

    private void publish(AiReplyJobs.Work work, CommentContent content) {
        // 교착 상태를 피하기 위해 참여자 행 → 작업 행 순서로 잠금
        Optional<AiParticipant> participant = participants.findParticipantByIdForUpdate(work.aiParticipantId());

        // 작업 도중 상태가 바뀌었을 수 있으니 확인 (AI 추방, 질문 삭제 등)
        if (!jobs.lockProcessing(work.id())) {
            return;
        }

        if (participant.isEmpty()) {
            jobs.cancel(work.id());
            return;
        }

        Optional<Comment> question = comments.findByIdForUpdate(work.questionCommentId());
        if (question.isEmpty()) {
            jobs.cancel(work.id());
            return;
        }

        Comment reply = commentService.publishAiReply(question.orElseThrow(), participant.orElseThrow(), content);
        jobs.succeed(work.id(), reply.getId());
    }

    private String passageText(Passage passage) {
        return passage.getSentences().stream()
                .map(Sentence::getContent)
                .collect(Collectors.joining());
    }

    private record AnswerableQuestion(Comment question, AiParticipant participant) {
    }
}
