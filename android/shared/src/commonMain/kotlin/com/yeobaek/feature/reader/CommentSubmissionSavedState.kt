package com.yeobaek.feature.reader

import androidx.lifecycle.SavedStateHandle

internal class CommentSubmissionSavedState(private val savedState: SavedStateHandle) {
    fun restore(): CommentSubmissionState = savedState.get<String>(CONTENT_KEY)?.let { content ->
        CommentSubmissionState.AwaitingResult(
            content,
            savedState.get<LongArray>(IDS_KEY)?.toList().orEmpty(),
            savedState[AI_TARGET_KEY],
        )
    } ?: CommentSubmissionState.Idle

    fun save(submission: CommentSubmissionState) {
        val pending = when (submission) {
            CommentSubmissionState.Idle, is CommentSubmissionState.Failed -> null

            is CommentSubmissionState.Submitting -> if (submission.editedCommentId == null) {
                CommentSubmissionState.AwaitingResult(
                    submission.content,
                    submission.previousCommentIds,
                    submission.questionTargetAiParticipantId,
                )
            } else {
                null
            }

            is CommentSubmissionState.AwaitingResult -> submission
        }
        savedState[CONTENT_KEY] = pending?.content
        savedState[IDS_KEY] = pending?.previousCommentIds?.toLongArray()
        savedState[AI_TARGET_KEY] = pending?.questionTargetAiParticipantId
    }

    fun clear() {
        savedState.remove<String>(CONTENT_KEY)
        savedState.remove<LongArray>(IDS_KEY)
        savedState.remove<Long>(AI_TARGET_KEY)
    }

    private companion object {
        const val CONTENT_KEY = "commentSheetUncertainContent"
        const val IDS_KEY = "commentSheetUncertainCommentIds"
        const val AI_TARGET_KEY = "commentSheetUncertainAiParticipantId"
    }
}
