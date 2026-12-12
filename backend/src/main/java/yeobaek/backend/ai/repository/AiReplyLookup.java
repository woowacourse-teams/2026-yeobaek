package yeobaek.backend.ai.repository;

import yeobaek.backend.ai.domain.AiReplyJob.Status;

public record AiReplyLookup(Status status, Long replyCommentId, Long existingQuestionId) {
}
