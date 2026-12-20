package yeobaek.backend.ai.service;

import java.util.Map;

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
