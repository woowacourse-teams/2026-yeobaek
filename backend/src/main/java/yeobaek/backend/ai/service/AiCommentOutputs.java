package yeobaek.backend.ai.service;

import static yeobaek.backend.ai.service.AiGenerationFailure.UNUSABLE_OUTPUT;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import yeobaek.backend.comment.domain.vo.CommentContent;

// 제공자와 관리자 제출이 같은 규칙으로 모델 출력을 해석하도록 한곳에 둔다.
final class AiCommentOutputs {

    private AiCommentOutputs() {
    }

    static CommentContent reply(String text) {
        try {
            return new CommentContent(text.strip());
        } catch (IllegalArgumentException exception) {
            throw new AiGenerationException(UNUSABLE_OUTPUT, "AI 답변을 댓글로 쓸 수 없습니다.", null, exception)
                    .withOutput(text);
        }
    }

    static AiAutoCommentDraft draft(String text) {
        JsonNode draft;
        try {
            draft = AiHttp.jsonMapper().readTree(text);
        } catch (JacksonException exception) {
            throw new AiGenerationException(UNUSABLE_OUTPUT, "AI 자동 댓글 응답을 해석할 수 없습니다.", null, exception)
                    .withOutput(text);
        }

        JsonNode sentenceNumber = draft.path("sentenceNumber");
        JsonNode content = draft.path("content");
        if (!sentenceNumber.isIntegralNumber() || !content.isString()) {
            throw new AiGenerationException(UNUSABLE_OUTPUT, "AI 자동 댓글 응답 형식이 올바르지 않습니다.")
                    .withOutput(text);
        }
        return new AiAutoCommentDraft(sentenceNumber.asInt(), content.asString().strip());
    }

    // 생성 뒤 검증에서 버린 초안도 모델이 낸 형식 그대로 다시 볼 수 있게 한다.
    static String text(AiAutoCommentDraft draft) {
        return AiHttp.jsonMapper().writeValueAsString(draft);
    }
}
