package yeobaek.backend.ai.service;

// 관리자가 제출한 응답의 처리 결과. 게시했으면 댓글 ID를, 질문 삭제나 AI 추방으로 작업을 취소했으면 취소 사유를 담는다.
public record AiGenerationSubmission(Long commentId, String cancelReason) {

    static AiGenerationSubmission published(Long commentId) {
        return new AiGenerationSubmission(commentId, null);
    }

    static AiGenerationSubmission cancelled(String reason) {
        return new AiGenerationSubmission(null, reason);
    }
}
