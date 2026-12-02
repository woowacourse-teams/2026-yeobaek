package com.yeobaek.feature.reader.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yeobaek.core.designsystem.theme.YeobaekMaruBuri
import com.yeobaek.core.readersettings.ReaderLayout

@Composable
internal fun ReaderChapterTitle(
    title: String,
    layout: ReaderLayout,
    modifier: Modifier = Modifier,
) {
    val fontSize = layout.fontSize + 4
    Text(
        text = title,
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 48.dp, bottom = 32.dp)
            .semantics { heading() },
        style = MaterialTheme.typography.titleLarge.copy(
            fontFamily = YeobaekMaruBuri,
            fontWeight = FontWeight.Medium,
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.6f).sp,
            letterSpacing = 1.sp,
        ),
        textAlign = TextAlign.Center,
    )
}
