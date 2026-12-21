package yeobaek.backend.ai.service;

import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.comment.domain.vo.CommentContent;

interface AiCommentGenerator {

    AiProvider provider();

    String model();

    boolean isConfigured();

    CommentContent generateReply(AiReplyPrompt prompt);

    AiAutoCommentDraft generateAutoComment(AiAutoCommentPrompt prompt);

    // 회복 확인용 최소 생성 요청. 생성 경로를 그대로 거쳐야 생성만 안 되는 장애를 회복으로 오판하지 않는다.
    void probe();
}
