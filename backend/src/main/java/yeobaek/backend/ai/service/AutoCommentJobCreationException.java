package yeobaek.backend.ai.service;

import lombok.Getter;

@Getter
class AutoCommentJobCreationException extends RuntimeException {

    private final Long eventId;

    AutoCommentJobCreationException(Long eventId, RuntimeException cause) {
        super("자동 댓글 작업 생성에 실패했습니다: eventId=" + eventId, cause);
        this.eventId = eventId;
    }
}
