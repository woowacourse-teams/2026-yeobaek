package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.ai.domain.AiAutoCommentJob;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiUnusableOutput;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.support.IntegrationTest;

class AiUnusableOutputRecordsTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiUnusableOutputRecords records;

    private Long jobId;

    @BeforeEach
    void setUp() {
        var book = new Book(new BookTitle("출력 실패 기록 도서"), null, null, 2, null, null, null, null, null);
        entityManager.persist(book);
        var club = new Club(new ClubName("출력 실패 모임"), book, new JoinCode("UNUSE1"));
        entityManager.persist(club);
        var persona = new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다");
        entityManager.persist(persona);
        var participant = new AiParticipant(club, persona);
        entityManager.persist(participant);
        var job = new AiAutoCommentJob(participant.getId(), new PassageRange(1, 2), LocalDateTime.now());
        entityManager.persist(job);
        entityManager.flush();
        jobId = job.getId();
    }

    /**
     * 목적: 모델 출력은 매번 달라 다시 호출해도 재현되지 않으므로, 관리자가 실제로 나온 출력을 보고 원인을 고칠 수 있게 한다.
     * 방법: 모델 출력 실패를 낸 서비스·모델·사유·출력을 작업에 묶어 저장하고 작업으로 다시 읽는지 확인한다.
     * 근거: docs/Better_Stack_연동.md의 AI 생성 작업 지표.
     */
    @Test
    @DisplayName("모델 출력 실패의 서비스·모델·사유·출력 원문을 작업에 묶어 남긴다")
    void recordsUnusableOutput() {
        records.recordAutoComment(jobId, unusableOutput("{\"sentenceNumber\":9,\"content\":\"댓글\"}"));
        entityManager.flush();
        entityManager.clear();

        assertThat(records.ofAutoCommentJob(jobId))
                .extracting(AiUnusableOutput::getProvider, AiUnusableOutput::getModel, AiUnusableOutput::getReason,
                        AiUnusableOutput::getOutput)
                .containsExactly(tuple(AiProvider.ANTHROPIC, "claude-haiku-5-5",
                        "AI가 고른 문장 번호가 범위 밖입니다: 9", "{\"sentenceNumber\":9,\"content\":\"댓글\"}"));
    }

    @Test
    @DisplayName("모델 출력 실패가 아니거나 출력을 낸 서비스를 모르면 남기지 않는다")
    void ignoresOtherFailures() {
        records.recordAutoComment(jobId, new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류")
                .attributedTo(AiProvider.OPENAI, "gpt-4.1-mini"));
        records.recordAutoComment(jobId,
                new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "잘림").withOutput("잘린 답"));
        entityManager.flush();

        assertThat(records.ofAutoCommentJob(jobId)).isEmpty();
    }

    @Test
    @DisplayName("보관 기간이 지난 기록만 지운다")
    void purgesOnlyExpiredRecords() {
        LocalDateTime now = LocalDateTime.now();
        entityManager.persist(AiUnusableOutput.ofAutoCommentJob(jobId, AiProvider.OPENAI, "gpt-4.1-mini", "오래된 실패",
                "오래된 출력", now.minus(AiUnusableOutputRecords.RETENTION).minusMinutes(1)));
        entityManager.persist(AiUnusableOutput.ofAutoCommentJob(jobId, AiProvider.OPENAI, "gpt-4.1-mini", "최근 실패",
                "최근 출력", now.minus(AiUnusableOutputRecords.RETENTION).plusMinutes(1)));
        entityManager.flush();

        records.purge();
        entityManager.clear();

        assertThat(records.ofAutoCommentJob(jobId)).extracting(AiUnusableOutput::getReason).containsExactly("최근 실패");
    }

    private static AiGenerationException unusableOutput(String output) {
        return new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "AI가 고른 문장 번호가 범위 밖입니다: 9")
                .attributedTo(AiProvider.ANTHROPIC, "claude-haiku-5-5")
                .withOutput(output);
    }
}
