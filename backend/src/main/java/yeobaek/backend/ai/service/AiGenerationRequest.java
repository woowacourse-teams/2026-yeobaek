package yeobaek.backend.ai.service;

public record AiGenerationRequest(String instructions, String input, String outputFormat, String cancelReason) {

    static AiGenerationRequest of(String instructions, String input, String outputFormat) {
        return new AiGenerationRequest(instructions, input, outputFormat, null);
    }

    static AiGenerationRequest cancelled(String reason) {
        return new AiGenerationRequest(null, null, null, reason);
    }

    public boolean isCancelled() {
        return cancelReason != null;
    }
}
