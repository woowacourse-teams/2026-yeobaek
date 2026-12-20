package yeobaek.backend.ai.service;

public record AiGenerationSubmission(Long commentId, String cancelReason) {

    static AiGenerationSubmission published(Long commentId) {
        return new AiGenerationSubmission(commentId, null);
    }

    static AiGenerationSubmission cancelled(String reason) {
        return new AiGenerationSubmission(null, reason);
    }
}
