package yeobaek.backend.ai.service;

import java.util.Map;

// 워커가 외부 AI에 보낼 요청 본문. 질문 삭제나 AI 추방으로 생성할 대상이 없으면 본문 대신 취소 사유를 담는다.
public record AiGenerationRequest(Map<String, Object> body, String cancelReason) {

    public AiGenerationRequest {
        body = Map.copyOf(body);
    }

    static AiGenerationRequest of(Map<String, Object> body) {
        return new AiGenerationRequest(body, null);
    }

    static AiGenerationRequest cancelled(String reason) {
        return new AiGenerationRequest(Map.of(), reason);
    }

    public boolean isCancelled() {
        return cancelReason != null;
    }
}
