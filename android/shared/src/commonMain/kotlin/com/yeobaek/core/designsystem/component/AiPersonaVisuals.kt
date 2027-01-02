package com.yeobaek.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage

@Composable
internal fun AiPersonaAvatar(name: String, profileImageUrl: String?, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier.clip(CircleShape).background(colors.surfaceVariant).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().take(1),
            color = colors.secondary,
            fontWeight = FontWeight.Bold,
        )
        if (!profileImageUrl.isNullOrBlank()) {
            AsyncImage(
                model = profileImageUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
internal fun AiPersonaBadge() {
    val colors = MaterialTheme.colorScheme
    Text(
        text = "AI",
        style = MaterialTheme.typography.labelSmall,
        color = colors.secondary,
        modifier = Modifier.background(colors.secondaryContainer, CircleShape).padding(horizontal = 7.dp),
    )
}
