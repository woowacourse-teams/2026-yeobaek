package com.yeobaek.feature.reader.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yeobaek.core.common.isLandscape
import com.yeobaek.core.readersettings.ReaderLayout
import com.yeobaek.feature.reader.AiQuestionRetryUiState
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.CommentSheetUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentBottomSheet(
    uiState: CommentSheetUiState,
    layout: ReaderLayout,
    actions: CommentSheetActions,
    isLikeEnabled: Boolean,
    onGoToText: () -> Unit,
    modifier: Modifier = Modifier,
    waitingAiQuestionIds: Set<Long> = emptySet(),
    aiQuestionRetry: AiQuestionRetryUiState = AiQuestionRetryUiState(),
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val landscape = isLandscape()
    ModalBottomSheet(
        onDismissRequest = actions.onDismiss,
        modifier = modifier,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        scrimColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (landscape) 20.dp else 35.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .background(
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                            shape = CircleShape,
                        ),
                )
            }
        },
    ) {
        CommentThreadContent(
            uiState = uiState,
            layout = layout,
            actions = actions,
            isLikeEnabled = isLikeEnabled,
            onGoToText = onGoToText,
            waitingAiQuestionIds = waitingAiQuestionIds,
            aiQuestionRetry = aiQuestionRetry,
            isVisible = sheetState.isVisible,
            compact = landscape,
            modifier = Modifier.fillMaxWidth().fillMaxHeight(if (landscape) 1f else 0.72f),
        )
    }
}
