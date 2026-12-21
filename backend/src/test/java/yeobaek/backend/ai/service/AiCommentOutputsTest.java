package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import yeobaek.backend.comment.domain.vo.CommentContent;

class AiCommentOutputsTest {

    @Test
    @DisplayName("답변 원문의 앞뒤 공백을 지워 댓글 내용으로 쓴다")
    void stripsReply() {
        assertThat(AiCommentOutputs.reply("\n 함께 생각해 봅시다. \n")).isEqualTo(new CommentContent("함께 생각해 봅시다."));
    }

    /**
     * 목적: 모델이 지침을 어긴 출력 때문에 멀쩡한 서비스를 끊지 않는다.
     * 방법: 댓글로 쓸 수 없는 출력을 서비스 장애와 다른 모델 출력 문제로 구분하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("빈 답변은 모델 출력 문제로 구분한다")
    void blankReplyIsUnusableOutput() {
        assertThatThrownBy(() -> AiCommentOutputs.reply("  "))
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(AiGenerationFailure.UNUSABLE_OUTPUT));
    }

    @Test
    @DisplayName("자동 댓글 JSON에서 문장 번호와 내용을 읽는다")
    void readsDraft() {
        assertThat(AiCommentOutputs.draft("{\"sentenceNumber\":2,\"content\":\" 댓글 \"}"))
                .isEqualTo(new AiAutoCommentDraft(2, "댓글"));
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"문장 1번에 댓글", "{\"sentenceNumber\":\"2\",\"content\":\"댓글\"}", "{\"content\":\"댓글\"}"})
    @DisplayName("JSON이 아니거나 필드 형식이 다르면 모델 출력 문제로 구분한다")
    void malformedDraftIsUnusableOutput(String text) {
        assertThatThrownBy(() -> AiCommentOutputs.draft(text))
                .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(List.of(
                        exception.getFailure(), exception.getOutput()))
                        .containsExactly(AiGenerationFailure.UNUSABLE_OUTPUT, text));
    }
}
