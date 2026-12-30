package com.yeobaek.feature.reader.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yeobaek.data.model.CommentWriterType
import com.yeobaek.feature.reader.model.CommentUiModel

internal data class AiCommentExposure(val sentenceId: Long, val commentId: Long, val aiParticipantId: Long)

internal fun CommentUiModel.aiExposure(sentenceId: Long): AiCommentExposure? {
    val participantId = aiParticipantId ?: return null
    if (writerType != CommentWriterType.AI) return null
    return AiCommentExposure(sentenceId, commentId, participantId)
}

@Composable
internal fun TrackAiCommentExposure(
    listState: LazyListState,
    isVisible: Boolean,
    commentsByKey: Map<Any, AiCommentExposure>,
    onShown: (AiCommentExposure) -> Unit,
    visitKey: Long? = null,
) {
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val shown = remember(listState, visitKey) { mutableSetOf<Long>() }
    val currentComments by rememberUpdatedState(commentsByKey)
    val reportShown by rememberUpdatedState(onShown)
    val isForeground = lifecycleState.isAtLeast(Lifecycle.State.RESUMED)
    val hasComments = commentsByKey.isNotEmpty()

    LaunchedEffect(listState, visitKey, isVisible, isForeground, hasComments) {
        if (!isVisible || !isForeground || !hasComments) return@LaunchedEffect
        snapshotFlow {
            val layout = listState.layoutInfo
            layout.visibleItemsInfo.mapNotNull { item ->
                currentComments[item.key]?.takeIf {
                    item.size > 0 &&
                        item.offset < layout.viewportEndOffset &&
                        item.offset + item.size > layout.viewportStartOffset
                }
            }
        }.collect { visible ->
            visible.forEach { comment ->
                if (shown.add(comment.commentId)) reportShown(comment)
            }
        }
    }
}
