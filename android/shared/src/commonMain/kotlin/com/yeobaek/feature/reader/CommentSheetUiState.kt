package com.yeobaek.feature.reader

import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.analytics.CommentSheetSource
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.feature.reader.model.CommentUiModel

data class CommentSheetUiState(
    val sentenceId: Long,
    val sentenceContent: String,
    val source: CommentSheetSource = CommentSheetSource.READER,
    val targetPassageSequence: Int? = null,
    val comments: List<CommentUiModel> = emptyList(),
    val scrollToLatestPending: Boolean = false,
    val input: String = "",
    val editingCommentId: Long? = null,
    val deletingCommentId: Long? = null,
    val isLoading: Boolean = false,
    val submission: CommentSubmissionState = CommentSubmissionState.Idle,
    val isDeleting: Boolean = false,
    val loadError: ApiErrorUi? = null,
    val deleteErrorMessage: String? = null,
    val likeErrorMessage: String? = null,
    val reportState: ReportState = ReportState.Idle,
    val openedInPanel: Boolean = false,
    val isPanelDeleteOnly: Boolean = false,
) {
    val isSubmitting: Boolean get() = submission is CommentSubmissionState.Submitting

    val canSwitchSentence: Boolean
        get() = input.isEmpty() && editingCommentId == null && deletingCommentId == null && !isSubmitting && !isDeleting
}

sealed class ReportState {
    data object Idle : ReportState()
    data object Loading : ReportState()
    data object Success : ReportState()
    data class Failure(val message: String) : ReportState()
}

internal fun CommentSheetUiState.withCommentsLoaded(comments: List<CommentUiModel>): CommentSheetUiState {
    val pending = submission as? CommentSubmissionState.AwaitingResult
    val creationConfirmed = pending != null &&
        comments.any {
            it.isMine && it.content == pending.content && it.commentId !in pending.previousCommentIds
        }
    return copy(
        comments = comments,
        input = if (creationConfirmed && input.trim() == pending.content) "" else input,
        isLoading = false,
        loadError = null,
        submission = when {
            pending != null && !creationConfirmed -> pending

            submission is CommentSubmissionState.Failed && submission.error.recovery == ApiRecovery.EDIT_INPUT ->
                submission

            else -> CommentSubmissionState.Idle
        },
    )
}

class CommentSheetActions(
    val onDismiss: () -> Unit,
    val onRetry: () -> Unit,
    val onInputChange: (String) -> Unit,
    val onSubmit: (CommentPresentation) -> Unit,
    val onEdit: (commentId: Long) -> Unit,
    val onEditCancel: () -> Unit,
    val onDelete: (commentId: Long) -> Unit,
    val onDeleteCancel: () -> Unit,
    val onDeleteConfirm: () -> Unit,
    val onReport: (commentId: Long) -> Unit,
    val onReportResultConsumed: () -> Unit,
    val onScrollToLatestConsumed: (Long) -> Unit,
    val onLike: (commentId: Long) -> Unit,
    val onLikeErrorConsumed: () -> Unit,
    val onContentsShown: (Long) -> Unit = {},
    val onComposeStarted: (Long, CommentPresentation) -> Unit = { _, _ -> },
)
