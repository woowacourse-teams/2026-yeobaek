package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.repository.AiUnusableOutputRepository;

@ExtendWith(MockitoExtension.class)
class AiUnusableOutputRecordsSaveFailureTest {

    @Mock
    private AiUnusableOutputRepository outputs;
    @InjectMocks
    private AiUnusableOutputRecords records;

    @Test
    @DisplayName("출력 실패 기록을 남기지 못해도 작업의 실패 처리로 예외를 전파하지 않는다")
    void doesNotPropagateSaveFailure() {
        given(outputs.save(any())).willThrow(new DataAccessResourceFailureException("DB 연결 끊김"));
        var failure = new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "출력 상한에 잘림")
                .attributedTo(AiProvider.OPENAI, "gpt-4.1-mini")
                .withOutput("잘린 답");

        assertThatCode(() -> records.recordReply(1L, failure)).doesNotThrowAnyException();
    }
}
