package yeobaek.backend.ai.domain;

public enum AiGenerationSource {
    OPENAI,
    ANTHROPIC,
    GEMINI,
    // 관리자가 다른 AI 도구로 만든 응답을 제출했다. 어떤 도구를 썼는지는 서버가 알 수 없다.
    ADMIN
}
