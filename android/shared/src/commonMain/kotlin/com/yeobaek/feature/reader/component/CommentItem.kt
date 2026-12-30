package com.yeobaek.feature.reader.component

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.component.AiPersonaAvatar
import com.yeobaek.core.designsystem.component.AiPersonaBadge
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentWriterType
import com.yeobaek.feature.reader.model.CommentUiModel

@Composable
fun CommentItem(
    comment: CommentUiModel,
    isLikeEnabled: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onReport: () -> Unit,
    onLike: () -> Unit,
    modifier: Modifier = Modifier,
    reserveLikeCountSpace: Boolean = false,
    isWaitingForAiReply: Boolean = false,
    onRetryAiQuestion: (() -> Unit)? = null,
    isRetryingAiQuestion: Boolean = false,
) {
    val focusManager = LocalFocusManager.current
    var isMenuExpanded by remember(comment.commentId) {
        mutableStateOf(false)
    }

    val menuItems = if (comment.isMine) {
        listOf(
            CommentMenuItem(text = "수정", onClick = onEdit),
            CommentMenuItem(text = "삭제", isWarning = true, onClick = onDelete),
        )
    } else {
        listOf(
            CommentMenuItem(text = "신고", isWarning = true, onClick = onReport),
        )
    }
    val longPressLabel = if (comment.isMine) "댓글 수정 및 삭제 메뉴 열기" else "댓글 신고 메뉴 열기"
    val menuButtonDescription = if (comment.isMine) "댓글 메뉴 열기" else "댓글 신고하기"

    val commentGestures = Modifier
        .pointerInput(comment.commentId, focusManager) {
            detectTapGestures(
                onTap = { focusManager.clearFocus() },
                onLongPress = {
                    isMenuExpanded = true
                },
            )
        }
        .semantics {
            onLongClick(label = longPressLabel) {
                isMenuExpanded = true
                true
            }
        }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(commentGestures),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth()) {
                CommentContent(
                    comment = comment,
                    modifier = Modifier.weight(1f),
                )
                CommentActions(
                    likedByMe = comment.likedByMe,
                    likeCount = comment.likeCount,
                    isLikeEnabled = isLikeEnabled,
                    onMenuClick = { isMenuExpanded = true },
                    onLike = onLike,
                    menuButtonDescription = menuButtonDescription,
                    modifier = Modifier.padding(end = 16.dp),
                    reserveLikeCountSpace = reserveLikeCountSpace,
                )
            }
            AiReplyStatusLine(
                status = comment.aiReplyStatus,
                isWaiting = isWaitingForAiReply,
                onRetry = onRetryAiQuestion,
                isRetrying = isRetryingAiQuestion,
                modifier = Modifier.padding(start = 42.dp, end = 16.dp),
            )
        }

        CommentMenu(
            expanded = isMenuExpanded,
            items = menuItems,
            onDismissRequest = { isMenuExpanded = false },
            modifier = Modifier.padding(top = 32.dp),
        )
    }
}

@Composable
private fun CommentContent(
    comment: CommentUiModel,
    modifier: Modifier = Modifier,
) {
    val isAi = comment.writerType == CommentWriterType.AI
    Column(
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
        ) {
            if (isAi) {
                AiPersonaAvatar(comment.nickname, comment.profileImageUrl, Modifier.size(32.dp))
            } else {
                CommentAvatar(nickname = comment.nickname)
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = comment.nickname,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 12.sp),
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = if (isAi) 1 else Int.MAX_VALUE,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (isAi) AiPersonaBadge()
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = comment.displayCreatedAt,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.width(42.dp))
            Text(comment.content, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
    }
}

@Composable
private fun AiReplyStatusLine(
    status: AiReplyStatus?,
    isWaiting: Boolean,
    onRetry: (() -> Unit)?,
    isRetrying: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val text = when (status) {
        AiReplyStatus.PENDING -> if (isWaiting) "AI가 답변을 준비하고 있어요" else "답변은 나중에 이 댓글창에서 확인할 수 있어요"
        AiReplyStatus.FAILED -> "AI 답변을 생성하지 못했어요"
        AiReplyStatus.REJECTED -> "AI가 답변을 거절했어요"
        AiReplyStatus.CANCELLED -> "AI 답변을 볼 수 없어요"
        AiReplyStatus.SUCCEEDED, null -> return
    }
    val warning = status == AiReplyStatus.FAILED || status == AiReplyStatus.REJECTED
    Row(
        modifier = modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isWaiting && status == AiReplyStatus.PENDING) {
            CircularProgressIndicator(
                modifier = Modifier.size(12.dp).semantics { contentDescription = "AI 답변 대기 중" },
                strokeWidth = 1.dp,
                color = colors.tertiary,
                trackColor = colors.outlineVariant,
            )
        }
        Text(
            text = text,
            modifier = Modifier.weight(1f, fill = false),
            style = MaterialTheme.typography.bodySmall,
            color = if (warning) colors.error else colors.tertiary,
        )
        if (status == AiReplyStatus.FAILED && onRetry != null) {
            Text(
                text = "다시 시도",
                modifier = Modifier.clickable(enabled = !isRetrying, role = Role.Button, onClick = onRetry),
                style = MaterialTheme.typography.bodySmall,
                color = if (isRetrying) colors.outline else colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun CommentAvatar(
    nickname: String,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(32.dp)
            .background(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = CircleShape,
            )
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = nickname.firstOrNull()?.toString().orEmpty(),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
        )
    }
}

@Preview(showBackground = true, name = "타인 댓글")
@Composable
private fun OtherCommentItemPreview() {
    YeobaekTheme {
        CommentItem(
            isLikeEnabled = true,
            comment = CommentUiModel(
                commentId = 7,
                memberId = 2,
                nickname = "지수",
                content = "이 문장에서 멈칫했어요.",
                createdAt = "2026-08-05T14:30:00",
                updatedAt = null,
                isMine = false,
                likeCount = 12,
                likedByMe = true,
            ),
            onEdit = {},
            onDelete = {},
            onReport = {},
            onLike = {},
        )
    }
}

@Preview(showBackground = true, name = "내 댓글")
@Composable
private fun MyCommentItemPreview() {
    YeobaekTheme {
        CommentItem(
            isLikeEnabled = true,
            comment = CommentUiModel(
                commentId = 12,
                memberId = 1,
                nickname = "나",
                content = "호감의 이유가 아주 선명하게 드러나는 문단 같아요.",
                createdAt = "2026-08-09T13:10:00",
                updatedAt = null,
                isMine = true,
                likeCount = 3,
            ),
            onEdit = {},
            onDelete = {},
            onReport = {},
            onLike = {},
        )
    }
}
