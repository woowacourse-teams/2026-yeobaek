package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiReplyPromptTest {

    private final AiReplyPrompt prompt = new AiReplyPrompt(
            "따뜻한 말투로 답하세요.",
            "문맥을 읽는 책",
            List.of("김작가", "이작가"),
            "창문 너머로 빛이 스며들었다.",
            List.of("새벽의 골목은 고요했다.", "창문 너머로 빛이 스며들었다.", "그는 천천히 문을 열었다."),
            "빛은 어떤 의미인가요?"
    );

    @Test
    @DisplayName("공통 답변 지침과 페르소나 지침을 함께 제공한다")
    void combinesCommonAndPersonaInstructions() {
        assertThat(prompt.instructions()).contains(
                "결말을 드러내지 마세요.",
                "1000자 이내",
                "마크다운 기호 없이 평문으로",
                "따뜻한 말투로 답하세요."
        );
    }

    @Test
    @DisplayName("관리자가 다른 AI 도구에 넣을 출력 형식으로 답변 길이 제한을 제공한다")
    void describesOutputFormat() {
        assertThat(prompt.outputFormat()).contains("1000자 이내", "텍스트");
    }

    @Test
    @DisplayName("도서 정보와 질문 대상 문장을 제공하고 본문 문맥과 독자의 질문을 구분한다")
    void separatesBookContextFromReaderQuestion() {
        assertThat(prompt.inputText().lines().toList()).containsSubsequence(
                "도서: 문맥을 읽는 책",
                "저자: 김작가, 이작가",
                "질문 대상 문장: 창문 너머로 빛이 스며들었다.",
                "본문 문맥:",
                "새벽의 골목은 고요했다.",
                "창문 너머로 빛이 스며들었다.",
                "그는 천천히 문을 열었다.",
                "독자의 질문: 빛은 어떤 의미인가요?"
        );
    }
}
