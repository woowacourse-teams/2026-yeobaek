package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiUnusableOutputsConverterTest {

    private final AiUnusableOutputsConverter converter = new AiUnusableOutputsConverter();

    @Test
    @DisplayName("제공자별 실패 수를 제공자 순서대로 저장하고 그대로 읽는다")
    void storesCountsInProviderOrder() {
        var outputs = AiUnusableOutputs.NONE.plus(AiProvider.GEMINI).plus(AiProvider.OPENAI).plus(AiProvider.OPENAI);

        String column = converter.convertToDatabaseColumn(outputs);

        assertThat(column).isEqualTo("OPENAI:2,GEMINI:1");
        assertThat(converter.convertToEntityAttribute(column))
                .isEqualTo(new AiUnusableOutputs(Map.of(AiProvider.OPENAI, 2, AiProvider.GEMINI, 1)));
    }

    @Test
    @DisplayName("실패가 없으면 빈 문자열로 저장하고 빈 기록으로 읽는다")
    void storesNoFailureAsEmpty() {
        assertThat(converter.convertToDatabaseColumn(AiUnusableOutputs.NONE)).isEmpty();
        assertThat(converter.convertToEntityAttribute("")).isEqualTo(AiUnusableOutputs.NONE);
    }
}
