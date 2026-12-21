package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiAutoCommentPromptTest {

    private final AiAutoCommentPrompt prompt = new AiAutoCommentPrompt(
            "따뜻한 말투로 말하세요.",
            "문맥을 읽는 책",
            List.of("김작가", "이작가"),
            "새벽의 골목은 고요했다.",
            List.of(List.of("창문 너머로 빛이 스며들었다.", "그는 눈을 떴다."), List.of("그는 천천히 문을 열었다."))
    );

    @Test
    @DisplayName("공통 지침에 댓글 길이 제한과 페르소나 지침을 함께 제공한다")
    void combinesCommonAndPersonaInstructions() {
        assertThat(prompt.instructions()).contains("결말을 드러내지 마세요.", "300자 이내", "따뜻한 말투로 말하세요.");
    }

    @Test
    @DisplayName("관리자가 다른 AI 도구에 넣을 출력 형식으로 워커가 해석하는 JSON 필드와 길이 제한을 제공한다")
    void describesOutputFormat() {
        assertThat(prompt.outputFormat()).contains("\"sentenceNumber\"", "\"content\"", "300자 이내", "JSON 객체 하나만");
    }

    @Test
    @DisplayName("앞 문단을 대상이 아닌 문맥으로 구분하고 범위의 문장에 문단을 넘어 이어지는 번호를 붙인다")
    void numbersSentencesAcrossParagraphs() {
        assertThat(prompt.inputText().lines().toList()).containsSubsequence(
                "도서: 문맥을 읽는 책",
                "저자: 김작가, 이작가",
                "앞 문단 (댓글 대상 아님):",
                "새벽의 골목은 고요했다.",
                "본문 (문장 번호와 문장):",
                "[1] 창문 너머로 빛이 스며들었다.",
                "[2] 그는 눈을 떴다.",
                "",
                "[3] 그는 천천히 문을 열었다."
        );
        assertThat(prompt.sentenceCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("책의 첫 구간처럼 앞 문단이 없으면 앞 문단 항목을 넣지 않는다")
    void omitsMissingPreviousParagraph() {
        var opening = new AiAutoCommentPrompt("지침", "책", List.of(), null, List.of(List.of("첫 문장.")));

        assertThat(opening.inputText()).doesNotContain("앞 문단");
    }

    @Test
    @DisplayName("댓글을 달 문장이 없으면 요청을 만들 수 없다")
    void rejectsEmptyRange() {
        assertThatThrownBy(() -> new AiAutoCommentPrompt("지침", "책", List.of(), null, List.of(List.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
