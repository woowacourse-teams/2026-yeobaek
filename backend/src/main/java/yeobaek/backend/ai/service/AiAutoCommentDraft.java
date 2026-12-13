package yeobaek.backend.ai.service;

/**
 * AI가 고른 문장 번호와 댓글 내용. 검증은 요청한 문장 수와 길이 정책을 아는 처리기가 맡는다.
 */
record AiAutoCommentDraft(int sentenceNumber, String content) {
}
