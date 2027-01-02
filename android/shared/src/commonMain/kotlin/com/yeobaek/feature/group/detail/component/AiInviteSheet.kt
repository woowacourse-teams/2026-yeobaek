package com.yeobaek.feature.group.detail.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_ai_persona_clear
import android.shared.generated.resources.ic_ai_persona_close
import android.shared.generated.resources.ic_ai_persona_search
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yeobaek.core.common.isLandscape
import com.yeobaek.core.designsystem.component.AiPersonaAvatar
import com.yeobaek.core.designsystem.component.YeobaekButton
import com.yeobaek.data.model.InvitableAiPersona
import com.yeobaek.feature.group.detail.AiInviteUiState
import com.yeobaek.feature.group.detail.GroupAiAction
import org.jetbrains.compose.resources.painterResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun AiInviteSheet(state: AiInviteUiState, onAction: (GroupAiAction) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shownPersonas = state.visiblePersonas
    val landscape = isLandscape()
    ModalBottomSheet(
        onDismissRequest = { onAction(GroupAiAction.CloseInvite) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        sheetGesturesEnabled = !state.isSubmitting,
        properties = ModalBottomSheetProperties(
            shouldDismissOnBackPress = !state.isSubmitting,
            shouldDismissOnClickOutside = !state.isSubmitting,
        ),
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        containerColor = colors.surface,
        scrimColor = colors.onSurface.copy(alpha = 0.28f),
        dragHandle = if (landscape) null else ({ BottomSheetDefaults.DragHandle() }),
    ) {
        val focusManager = LocalFocusManager.current
        Column(
            modifier = Modifier.fillMaxHeight(if (landscape) 1f else 0.86f).fillMaxWidth().imePadding()
                .padding(start = 16.dp, top = if (landscape) 8.dp else 0.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (landscape) 8.dp else 12.dp),
        ) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("함께 읽을 AI", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "함께 읽고 싶은 인물을 선택해 주세요.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = { onAction(GroupAiAction.CloseInvite) },
                    enabled = !state.isSubmitting,
                ) {
                    Image(
                        painter = painterResource(Res.drawable.ic_ai_persona_close),
                        contentDescription = "AI 초대 닫기",
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            AiPersonaSearchField(
                query = state.query,
                enabled = !state.isSubmitting,
                onChange = { onAction(GroupAiAction.Search(it)) },
            )
            if (!state.isLoading && state.loadError == null) {
                Text(
                    text = if (state.query.isBlank()) {
                        "초대할 수 있는 인물 ${shownPersonas.size}"
                    } else {
                        "검색 결과 ${shownPersonas.size}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                when {
                    state.isLoading -> CircularProgressIndicator()

                    state.loadError != null -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(state.loadError, color = colors.error, style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { onAction(GroupAiAction.RetryInvitable) }) { Text("다시 시도") }
                    }

                    shownPersonas.isEmpty() -> Text(
                        text = if (state.query.isBlank()) "초대할 수 있는 AI가 없어요" else "검색 결과가 없어요",
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )

                    else -> LazyColumn(
                        modifier = Modifier.align(Alignment.TopCenter),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(shownPersonas, key = { it.personaId }) { persona ->
                            AiInviteRow(
                                persona = persona,
                                checked = persona.personaId in state.selectedIds,
                                enabled = !state.isSubmitting,
                                onToggle = {
                                    focusManager.clearFocus()
                                    onAction(GroupAiAction.ToggleSelection(persona.personaId))
                                },
                            )
                        }
                    }
                }
            }
            state.submitError?.let { Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall) }
            YeobaekButton(
                text = "초대하기",
                enabled = state.canSubmit,
                onClick = {
                    focusManager.clearFocus()
                    onAction(GroupAiAction.SubmitInvite)
                },
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.secondary,
                    disabledContainerColor = colors.surfaceVariant,
                    disabledContentColor = colors.onSurfaceVariant,
                ),
                modifier = Modifier.heightIn(min = 48.dp).testTag("aiInviteSubmit"),
                shape = RoundedCornerShape(8.dp),
                textVerticalPadding = 0.dp,
            )
        }
    }
}

@Composable
private fun AiPersonaSearchField(query: String, enabled: Boolean, onChange: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .background(colors.surfaceVariant, RoundedCornerShape(12.dp))
            .padding(start = 16.dp, end = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(
            painter = painterResource(Res.drawable.ic_ai_persona_search),
            contentDescription = null,
            modifier = Modifier.size(20.dp),
        )
        BasicTextField(
            value = query,
            onValueChange = onChange,
            enabled = enabled,
            singleLine = true,
            textStyle = style.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            modifier = Modifier.weight(1f),
            decorationBox = { innerTextField ->
                Box {
                    if (query.isEmpty()) Text("이름으로 검색", style = style, color = colors.onSurfaceVariant)
                    innerTextField()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(enabled = enabled, onClick = { onChange("") }) {
                Image(
                    painter = painterResource(Res.drawable.ic_ai_persona_clear),
                    contentDescription = "검색어 지우기",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun AiInviteRow(persona: InvitableAiPersona, checked: Boolean, enabled: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 76.dp)
            .clip(shape)
            .background(if (checked) colors.surfaceVariant else colors.surface)
            .border(1.dp, if (checked) colors.secondary else colors.outlineVariant, shape)
            .toggleable(value = checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        AiPersonaAvatar(persona.name, persona.profileImageUrl, Modifier.size(44.dp))
        Text(
            text = persona.name,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
        AiCheckMark(checked, colors.secondary, colors.outline)
    }
}
