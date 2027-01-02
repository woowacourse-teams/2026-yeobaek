package com.yeobaek.feature.reader

import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.creationResultUncertainError

sealed interface CommentSubmissionState {
    data object Idle : CommentSubmissionState

    data class Submitting(
        val content: String,
        val previousCommentIds: List<Long>,
        val editedCommentId: Long?,
        val questionTargetAiParticipantId: Long? = null,
    ) : CommentSubmissionState

    class Failed private constructor(val error: ApiErrorUi) : CommentSubmissionState {
        companion object {
            internal fun from(error: ApiErrorUi, request: Submitting): CommentSubmissionState =
                when (error.recovery) {
                    ApiRecovery.CHECK_RESULT -> AwaitingResult(
                        request.content,
                        request.previousCommentIds,
                        request.questionTargetAiParticipantId,
                    )

                    ApiRecovery.RETRY, ApiRecovery.EDIT_INPUT, ApiRecovery.GO_BACK -> Failed(error)
                }
        }
    }

    data class AwaitingResult(
        val content: String,
        val previousCommentIds: List<Long>,
        val questionTargetAiParticipantId: Long? = null,
    ) : CommentSubmissionState
}

internal val CommentSubmissionState.error: ApiErrorUi?
    get() = when (this) {
        CommentSubmissionState.Idle, is CommentSubmissionState.Submitting -> null
        is CommentSubmissionState.Failed -> error
        is CommentSubmissionState.AwaitingResult -> creationResultUncertainError()
    }

internal val CommentSubmissionState.canSubmit: Boolean
    get() = when (this) {
        CommentSubmissionState.Idle -> true
        is CommentSubmissionState.Submitting, is CommentSubmissionState.AwaitingResult -> false
        is CommentSubmissionState.Failed -> error.canRetry
    }

internal fun CommentSubmissionState.afterInputChanged(): CommentSubmissionState = when (this) {
    CommentSubmissionState.Idle, is CommentSubmissionState.Submitting, is CommentSubmissionState.AwaitingResult -> this
    is CommentSubmissionState.Failed -> CommentSubmissionState.Idle
}
