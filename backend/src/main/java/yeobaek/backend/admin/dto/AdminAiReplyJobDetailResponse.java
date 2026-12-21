package yeobaek.backend.admin.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public record AdminAiReplyJobDetailResponse(
        AdminAiReplyJobResponse job,
        @Schema(description = "워커의 요청을 제공자와 무관하게 나눈 것. 조회 시점 데이터로 만든다. 취소 사유가 있으면 null")
        AdminAiGenerationRequestResponse generationRequest,
        @Schema(description = "질문 삭제(question_deleted)나 AI 추방(ai_expelled)으로 생성할 대상이 없으면 그 사유")
        String cancelReason,
        @Schema(description = "최근 30일 동안 이 작업에서 AI 서비스가 낸 쓸 수 없는 출력. 오래된 것부터")
        List<AdminAiUnusableOutputResponse> unusableOutputs
) {
}
