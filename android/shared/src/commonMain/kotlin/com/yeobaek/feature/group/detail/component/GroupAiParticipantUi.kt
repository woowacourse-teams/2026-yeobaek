package com.yeobaek.feature.group.detail.component

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_ai_persona_checked
import android.shared.generated.resources.ic_menu
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yeobaek.core.designsystem.component.AiPersonaAvatar
import com.yeobaek.core.designsystem.component.AiPersonaBadge
import com.yeobaek.data.model.AiParticipantModel
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun AiInviteEntryCard(onInviteClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, colors.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "함께 읽을 AI",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "다양한 인물과 함께 읽어요",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                )
            }
            Button(
                onClick = onInviteClick,
                modifier = Modifier.width(96.dp).height(36.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.secondary),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(horizontal = 8.dp),
            ) {
                Text("초대하기", maxLines = 1)
            }
        }
    }
}

@Composable
internal fun GroupAiParticipantRow(participant: AiParticipantModel, onExpel: () -> Unit) {
    var menuExpanded by remember(participant.aiParticipantId) { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AiPersonaAvatar(participant.name, participant.profileImageUrl, Modifier.size(32.dp))
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = participant.name,
                    modifier = Modifier.weight(1f, fill = false),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                AiPersonaBadge()
            }
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    painter = painterResource(Res.drawable.ic_menu),
                    contentDescription = "${participant.name} 메뉴",
                )
            }
        }
        MemberActionMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            text = "추방",
            onClick = {
                menuExpanded = false
                onExpel()
            },
            modifier = Modifier.padding(top = 32.dp),
        )
    }
}

@Composable
internal fun AiCheckMark(checked: Boolean, checkedColor: Color, uncheckedBorder: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(4.dp)
    val border = if (checked) checkedColor else uncheckedBorder
    Box(
        modifier = modifier.size(20.dp)
            .background(if (checked) checkedColor else MaterialTheme.colorScheme.surface, shape)
            .border(1.dp, border, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Image(
                painter = painterResource(Res.drawable.ic_ai_persona_checked),
                contentDescription = null,
                modifier = Modifier.size(width = 14.dp, height = 12.dp),
            )
        }
    }
}
