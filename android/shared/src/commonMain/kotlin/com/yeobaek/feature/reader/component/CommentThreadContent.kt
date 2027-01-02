package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_go_to_sentence
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.dp
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.readersettings.ReaderLayout
import com.yeobaek.feature.reader.AiQuestionRetryUiState
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.CommentSheetUiState
import com.yeobaek.feature.reader.ReportState
import com.yeobaek.feature.reader.canSubmit
import com.yeobaek.feature.reader.error
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun CommentThreadContent(
    uiState: CommentSheetUiState,
    layout: ReaderLayout,
    actions: CommentSheetActions,
    isLikeEnabled: Boolean,
    onGoToText: () -> Unit,
    modifier: Modifier = Modifier,
    waitingAiQuestionIds: Set<Long> = emptySet(),
    aiQuestionRetry: AiQuestionRetryUiState = AiQuestionRetryUiState(),
    isVisible: Boolean = true,
    compact: Boolean = false,
) {
    val commentListState = rememberLazyListState()
    val snackbarHostState = rememberCommentThreadFeedback(uiState, actions, isVisible)
    val focusManager = LocalFocusManager.current
    val aiComments: Map<Any, AiCommentExposure> = remember(uiState.sentenceId, uiState.comments) {
        uiState.comments.mapNotNull { it.aiExposure(uiState.sentenceId) }.associateBy { it.commentId }
    }
    TrackAiCommentExposure(
        listState = commentListState,
        isVisible = isVisible && !uiState.isLoading,
        commentsByKey = aiComments,
        visitKey = uiState.sentenceId,
        onShown = {
            actions.onAiCommentShown(it.sentenceId, it.commentId, it.aiParticipantId, CommentPresentation.BOTTOM_SHEET)
        },
    )

    LaunchedEffect(
        uiState.sentenceId,
        uiState.scrollToLatestPending,
        uiState.isLoading,
        uiState.loadError,
    ) {
        if (!uiState.scrollToLatestPending || uiState.isLoading || uiState.loadError != null) {
            return@LaunchedEffect
        }
        if (uiState.comments.isNotEmpty()) {
            commentListState.scrollToItem(uiState.comments.lastIndex)
        }
        actions.onScrollToLatestConsumed(uiState.sentenceId)
    }

    Box(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(focusManager) {
                    detectTapGestures(onTap = { focusManager.clearFocus() })
                },
        ) {
            SentenceQuote(
                content = uiState.sentenceContent,
                font = layout.font,
                modifier = Modifier.padding(horizontal = 24.dp),
                maxLines = if (compact) 2 else Int.MAX_VALUE,
            )
            Spacer(modifier = Modifier.height(if (compact) 12.dp else 22.dp))
            CommentList(
                uiState = uiState,
                isLikeEnabled = isLikeEnabled,
                onEdit = actions.onEdit,
                onDelete = actions.onDelete,
                onReport = actions.onReport,
                onLike = actions.onLike,
                waitingAiQuestionIds = waitingAiQuestionIds,
                aiQuestionRetry = aiQuestionRetry,
                onRetryAiQuestion = actions.onRetryAiQuestion,
                onRetry = actions.onRetry,
                modifier = Modifier.fillMaxWidth().weight(1f),
                listState = commentListState,
            )
            if (uiState.targetPassageSequence != null) {
                Button(
                    onClick = onGoToText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                ) {
                    Text(stringResource(Res.string.reader_go_to_sentence))
                }
            }
            CommentThreadInput(uiState, actions, CommentPresentation.BOTTOM_SHEET)
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 72.dp),
        )
    }
}

@Composable
fun rememberCommentThreadFeedback(
    uiState: CommentSheetUiState,
    actions: CommentSheetActions,
    isVisible: Boolean,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
): SnackbarHostState {
    val coroutineScope = rememberCoroutineScope()

    val contentsVisible = isVisible && !uiState.isLoading && uiState.loadError == null
    LaunchedEffect(uiState.sentenceId, contentsVisible) {
        if (contentsVisible) {
            withFrameNanos { }
            actions.onContentsShown(uiState.sentenceId)
        }
    }

    LaunchedEffect(uiState.reportState) {
        val message = when (val reportState = uiState.reportState) {
            is ReportState.Success -> "댓글을 신고했습니다."
            is ReportState.Failure -> reportState.message
            is ReportState.Idle, ReportState.Loading -> null
        } ?: return@LaunchedEffect

        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        }
        actions.onReportResultConsumed()
    }

    LaunchedEffect(uiState.likeErrorMessage) {
        val message = uiState.likeErrorMessage ?: return@LaunchedEffect
        snackbarHostState.currentSnackbarData?.dismiss()
        snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        actions.onLikeErrorConsumed()
    }

    return snackbarHostState
}

@Composable
fun CommentThreadInput(
    uiState: CommentSheetUiState,
    actions: CommentSheetActions,
    presentation: CommentPresentation,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
    onBeforeSubmit: () -> Unit = {},
) {
    val focusManager = LocalFocusManager.current
    uiState.submission.error?.let { error ->
        ApiErrorContent(
            error,
            modifier = Modifier.padding(horizontal = 24.dp),
            onCheckResult = actions.onRetry,
            onBack = actions.onDismiss,
        )
    }
    CommentInput(
        value = uiState.input,
        enabled = !uiState.isSubmitting && !uiState.isDeleting,
        submitEnabled =
            !uiState.isLoading && uiState.loadError == null && uiState.submission.canSubmit,
        isEditing = uiState.editingCommentId != null,
        onValueChange = actions.onInputChange,
        onSubmit = {
            onBeforeSubmit()
            actions.onSubmit(presentation)
            focusManager.clearFocus()
        },
        modifier = modifier,
        contentPadding = contentPadding,
        onInputFocused = {
            if (uiState.editingCommentId == null) actions.onComposeStarted(uiState.sentenceId, presentation)
        },
        onEditCancel = {
            actions.onEditCancel()
            focusManager.clearFocus()
        },
        aiQuestionAction = if (uiState.aiParticipants.isNotEmpty() && uiState.editingCommentId == null) {
            {
                AiQuestionTargetSelector(
                    participants = uiState.aiParticipants,
                    selectedId = uiState.questionTargetAiParticipantId,
                    enabled = uiState.canSelectAiQuestionTarget,
                    onSelected = actions.onAiQuestionTargetSelected,
                )
            }
        } else {
            null
        },
    )
}
