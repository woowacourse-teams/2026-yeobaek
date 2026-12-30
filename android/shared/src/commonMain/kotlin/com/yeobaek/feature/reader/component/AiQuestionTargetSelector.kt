package com.yeobaek.feature.reader.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_ai_question_chevron
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yeobaek.core.designsystem.component.AiPersonaAvatar
import com.yeobaek.data.model.AiParticipantModel
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun AiQuestionTargetSelector(
    participants: List<AiParticipantModel>,
    selectedId: Long?,
    enabled: Boolean,
    onSelected: (Long?) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val selected = participants.firstOrNull { it.aiParticipantId == selectedId }
    val directTarget = participants.singleOrNull().takeIf { selected == null }
    var expanded by remember { mutableStateOf(false) }

    Box {
        Row(
            modifier = Modifier
                .clickable(enabled = enabled, role = Role.Button) {
                    if (directTarget != null) {
                        onSelected(directTarget.aiParticipantId)
                    } else {
                        expanded = true
                    }
                }
                .heightIn(min = 36.dp)
                .padding(start = 16.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (selected != null) {
                AiPersonaAvatar(selected.name, selected.profileImageUrl, Modifier.size(20.dp))
            }
            Text(
                text = selected?.let { "${it.name}에게 묻기" } ?: "AI에게 묻기",
                modifier = Modifier.weight(1f, fill = false),
                color = if (enabled) colors.secondary else colors.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (directTarget == null) {
                Image(
                    painter = painterResource(Res.drawable.ic_ai_question_chevron),
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        DropdownMenu(
            expanded = expanded && enabled,
            onDismissRequest = { expanded = false },
            modifier = Modifier.widthIn(min = 180.dp, max = 240.dp),
            shape = RoundedCornerShape(12.dp),
            containerColor = colors.surface,
            tonalElevation = 0.dp,
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, colors.outlineVariant),
        ) {
            participants.forEach { participant ->
                DropdownMenuItem(
                    text = { Text(participant.name, style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        AiPersonaAvatar(participant.name, participant.profileImageUrl, Modifier.size(28.dp))
                    },
                    onClick = {
                        expanded = false
                        onSelected(participant.aiParticipantId)
                    },
                )
            }
            if (selected != null) {
                DropdownMenuItem(
                    text = { Text("일반 댓글", style = MaterialTheme.typography.labelMedium) },
                    onClick = {
                        expanded = false
                        onSelected(null)
                    },
                )
            }
        }
    }
}
