package com.yeobaek.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import com.yeobaek.core.readersettings.ReaderLayout

@Composable
internal fun readerBodyTextStyle(layout: ReaderLayout): TextStyle = MaterialTheme.typography.bodyLarge.copy(
    fontFamily = readerFontFamily(layout.font),
    fontSize = layout.fontSize.sp,
    lineHeight = (layout.fontSize * layout.lineSpacingPercent / 100f).sp,
)
