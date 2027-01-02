package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_comment_list_empty_message
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yeobaek.core.designsystem.component.LoadingContent
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.reader.AiQuestionRetryUiState
import com.yeobaek.feature.reader.CommentSheetUiState
import com.yeobaek.feature.reader.model.CommentUiModel
import org.jetbrains.compose.resources.stringResource

@Composable
fun CommentList(
    uiState: CommentSheetUiState,
    isLikeEnabled: Boolean,
    onEdit: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onReport: (Long) -> Unit,
    onLike: (Long) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    waitingAiQuestionIds: Set<Long> = emptySet(),
    aiQuestionRetry: AiQuestionRetryUiState = AiQuestionRetryUiState(),
    onRetryAiQuestion: (Long, Long) -> Unit = { _, _ -> },
) {
    if (uiState.loadError != null && uiState.comments.isNotEmpty()) {
        Column(modifier) {
            CommentListError(
                uiState.loadError.message,
                onRetry,
                canRetry = uiState.loadError.canRetry,
            )
            CommentList(
                uiState.copy(loadError = null), isLikeEnabled, onEdit, onDelete, onReport, onLike, onRetry,
                modifier = Modifier.weight(1f), listState = listState,
                waitingAiQuestionIds = waitingAiQuestionIds,
                aiQuestionRetry = aiQuestionRetry,
                onRetryAiQuestion = onRetryAiQuestion,
            )
        }
        return
    }
    when {
        uiState.isLoading -> LoadingContent(
            modifier = modifier,
        )

        uiState.loadError != null -> CommentListError(
            message = uiState.loadError.message,
            onRetry = onRetry,
            modifier = modifier,
            canRetry = uiState.loadError.canRetry,
        )

        uiState.comments.isEmpty() -> CommentListMessage(
            text = stringResource(Res.string.reader_comment_list_empty_message),
            modifier = modifier,
        )

        else -> {
            LazyColumn(
                modifier = modifier,
                state = listState,
                contentPadding = PaddingValues(
                    start = 24.dp,
                    end = 24.dp,
                    bottom = 12.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                items(
                    items = uiState.comments,
                    key = { comment -> comment.commentId },
                ) { comment ->
                    CommentItem(
                        comment = comment,
                        isLikeEnabled = isLikeEnabled,
                        onEdit = { onEdit(comment.commentId) },
                        onDelete = { onDelete(comment.commentId) },
                        onReport = { onReport(comment.commentId) },
                        onLike = { onLike(comment.commentId) },
                        isWaitingForAiReply = comment.commentId in waitingAiQuestionIds,
                        onRetryAiQuestion = if (aiQuestionRetry.canRetry(comment)) {
                            { onRetryAiQuestion(uiState.sentenceId, comment.commentId) }
                        } else {
                            null
                        },
                        isRetryingAiQuestion = comment.commentId in aiQuestionRetry.retryingQuestionIds,
                    )
                }
            }
        }
    }
}

@Composable
fun CommentListError(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    canRetry: Boolean = true,
    retryText: String = "다시 시도",
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = message,
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
        )
        if (canRetry) {
            TextButton(onClick = onRetry) { Text(retryText) }
        }
    }
}

@Composable
fun CommentListMessage(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Preview(showBackground = true, name = "댓글 목록")
@Composable
private fun CommentListPreview() {
    YeobaekTheme {
        CommentList(
            isLikeEnabled = true,
            uiState = CommentSheetUiState(
                sentenceId = 501,
                sentenceContent = "거짓 품위를 보이지 않았다는 말에 공감했어요.",
                comments = listOf(
                    CommentUiModel(
                        commentId = 10,
                        memberId = 5,
                        nickname = "하윤",
                        content = "젊은 선생님을 바라보는 시선이 재미있어요.",
                        createdAt = "2026-08-08T08:45:00",
                        updatedAt = null,
                        isMine = false,
                    ),
                    CommentUiModel(
                        commentId = 11,
                        memberId = 6,
                        nickname = "도윤",
                        content = "거짓 품위를 보이지 않았다는 말에 공감했어요.",
                        createdAt = "2026-08-08T18:20:00",
                        updatedAt = null,
                        isMine = false,
                    ),
                    CommentUiModel(
                        commentId = 12,
                        memberId = 1,
                        nickname = "나",
                        content = "호감의 이유가 아주 선명하게 드러나는 문단 같아요.",
                        createdAt = "2026-08-09T13:10:00",
                        updatedAt = null,
                        isMine = true,
                    ),
                ),
            ),
            onEdit = {},
            onDelete = {},
            onReport = {},
            onLike = {},
            onRetry = {},
        )
    }
}
