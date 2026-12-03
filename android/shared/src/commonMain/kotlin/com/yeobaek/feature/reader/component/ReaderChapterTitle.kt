package com.yeobaek.feature.reader.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.theme.readerFontFamily
import com.yeobaek.core.readersettings.ReaderLayout
import kotlinx.coroutines.delay

@Composable
internal fun ReaderChapterTitle(
    title: String,
    layout: ReaderLayout,
    modifier: Modifier = Modifier,
    viewport: Rect = Rect.Zero,
    exposureEnabled: Boolean = false,
    exposureSessionId: String? = null,
    onShown: () -> Unit = {},
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    val currentOnShown by rememberUpdatedState(onShown)
    val intersection = bounds.intersect(viewport)
    val sufficientlyVisible = bounds.width > 0f &&
        bounds.height > 0f &&
        intersection.width.coerceAtLeast(0f) * intersection.height.coerceAtLeast(0f) >= bounds.width * bounds.height / 2
    LaunchedEffect(exposureEnabled, sufficientlyVisible, exposureSessionId) {
        if (exposureEnabled && sufficientlyVisible && exposureSessionId != null) {
            delay(500)
            currentOnShown()
        }
    }
    val fontSize = layout.fontSize + 4
    Text(
        text = title,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp)
            .onGloballyPositioned { bounds = it.findRootCoordinates().localBoundingBoxOf(it, clipBounds = false) }
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge.copy(
            fontFamily = readerFontFamily(layout.font),
            fontWeight = FontWeight.Medium,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.6f).sp,
        ),
        textAlign = TextAlign.Center,
    )
}
