package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Map;

public record AdminAiReplyJobDetailResponse(
        AdminAiReplyJobResponse job,
        @Schema(description = "워커가 OpenAI Responses API에 보내는 요청 본문. 조회 시점의 데이터로 만든다. 취소 사유가 있으면 null")
        Map<String, Object> openAiRequest,
        @Schema(description = "질문 삭제(question_deleted)나 AI 추방(ai_expelled)으로 생성할 대상이 없으면 그 사유")
        String cancelReason
) {
}
