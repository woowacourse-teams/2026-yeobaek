package com.yeobaek.feature.group.detail.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yeobaek.core.designsystem.component.YeobaekButton
import com.yeobaek.core.designsystem.theme.YeobaekSurfaceElevated
import com.yeobaek.core.designsystem.theme.YeobaekTextStrong
import com.yeobaek.feature.group.detail.AiExpulsionUiState
import com.yeobaek.feature.group.detail.GroupAiAction
import com.yeobaek.feature.group.detail.withObjectParticle

@Composable
internal fun AiExpulsionDialog(state: AiExpulsionUiState, onAction: (GroupAiAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(8.dp)
    Dialog(
        onDismissRequest = { onAction(GroupAiAction.CloseExpulsion) },
        properties = DialogProperties(
            dismissOnBackPress = !state.isSubmitting,
            dismissOnClickOutside = !state.isSubmitting,
            usePlatformDefaultWidth = false,
        ),
    ) {
        Surface(
            modifier = Modifier.padding(horizontal = 20.dp).widthIn(max = 320.dp).fillMaxWidth(),
            color = YeobaekSurfaceElevated,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "${state.participant.name.withObjectParticle()} 추방할까요?",
                        style = MaterialTheme.typography.titleMedium,
                        color = YeobaekTextStrong,
                    )
                    Text(
                        "대기 중이거나 생성 중인 AI 답변은 취소돼요.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.tertiary,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .clip(shape)
                        .background(colors.surfaceVariant)
                        .border(1.dp, colors.outlineVariant, shape)
                        .toggleable(
                            value = state.deleteComments,
                            enabled = !state.isSubmitting,
                            role = Role.Checkbox,
                        ) { onAction(GroupAiAction.SetDeleteComments(it)) }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AiCheckMark(state.deleteComments, colors.primary, colors.tertiary)
                    Text(
                        "이 AI가 남긴 댓글도 삭제",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                state.error?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YeobaekButton(
                        text = "취소",
                        onClick = { onAction(GroupAiAction.CloseExpulsion) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.surfaceVariant,
                            contentColor = colors.onSurface,
                        ),
                        shape = shape,
                        textVerticalPadding = 0.dp,
                    )
                    YeobaekButton(
                        text = if (state.deleteComments) "삭제하고 추방" else "추방",
                        onClick = { onAction(GroupAiAction.ConfirmExpulsion) },
                        enabled = !state.isSubmitting,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError,
                        ),
                        shape = shape,
                        textVerticalPadding = 0.dp,
                    )
                }
            }
        }
    }
}
