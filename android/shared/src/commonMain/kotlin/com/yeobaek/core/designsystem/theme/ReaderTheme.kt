package com.yeobaek.core.designsystem.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import com.yeobaek.core.platform.ReaderSystemBars
import com.yeobaek.core.readersettings.ReaderTheme as ReaderThemeOption

@Immutable
data class ReaderColors(
    val highlight: Color,
    val underline: Color,
    val like: Color,
    val newComment: Color,
    val surfaceElevated: Color,
    val textStrong: Color,
    val textSubtle: Color,
    val neutralContainer: Color,
    val onNeutralContainer: Color,
)

private val lightReaderColors = ReaderColors(
    highlight = YeobaekHighlight,
    underline = YeobaekUnderline,
    like = YeobaekLike,
    newComment = Color(0xFFC3692C),
    surfaceElevated = YeobaekSurfaceElevated,
    textStrong = YeobaekTextStrong,
    textSubtle = YeobaekTextSubtle,
    neutralContainer = YeobaekNeutralContainer,
    onNeutralContainer = YeobaekOnNeutralContainer,
)

private val darkBackground = Color(0xFF201E1B)
private val darkSurface = Color(0xFF292622)
private val darkText = Color(0xFFEAEAEA)
private val darkSecondaryText = Color(0xFFBBBBBB)
private val darkSoft = Color(0xFF39332C)
private val darkAccent = Color(0xFFC6AA88)
private val darkBorder = Color(0xFF534A40)

private val darkReaderColors = ReaderColors(
    highlight = Color(0xFF514434),
    underline = darkAccent,
    like = Color(0xFFF08C94),
    newComment = Color(0xFFF0A36C),
    surfaceElevated = darkSurface,
    textStrong = darkText,
    textSubtle = darkSecondaryText,
    neutralContainer = darkSoft,
    onNeutralContainer = darkText,
)

val LocalReaderColors = staticCompositionLocalOf { lightReaderColors }

private val whiteScheme = YeobaekLightColorScheme.copy(background = Color.White)

private val darkScheme = darkColorScheme(
    primary = darkText,
    onPrimary = darkBackground,
    primaryContainer = darkSoft,
    onPrimaryContainer = darkText,
    secondary = darkAccent,
    onSecondary = darkBackground,
    secondaryContainer = darkReaderColors.highlight,
    onSecondaryContainer = darkText,
    tertiary = darkSecondaryText,
    onTertiary = darkBackground,
    tertiaryContainer = darkSoft,
    onTertiaryContainer = darkText,
    background = darkBackground,
    onBackground = darkText,
    surface = darkSurface,
    onSurface = darkText,
    surfaceVariant = darkSoft,
    onSurfaceVariant = Color(0xFFA6A6A6),
    surfaceTint = darkAccent,
    surfaceContainerLowest = darkBackground,
    surfaceContainerLow = darkSurface,
    surfaceContainer = darkSurface,
    surfaceContainerHigh = darkSoft,
    surfaceContainerHighest = darkSoft,
    surfaceBright = darkSoft,
    surfaceDim = darkBackground,
    inverseSurface = darkText,
    inverseOnSurface = darkBackground,
    inversePrimary = YeobaekInk,
    outline = darkBorder,
    outlineVariant = darkBorder,
    error = Color(0xFFFFAA97),
    onError = Color(0xFF4C1F16),
)

internal fun ReaderThemeOption.colorScheme(): ColorScheme =
    when (this) {
        ReaderThemeOption.WHITE -> whiteScheme
        ReaderThemeOption.DEFAULT -> YeobaekLightColorScheme
        ReaderThemeOption.DARK -> darkScheme
    }

@Composable
fun ReaderTheme(
    theme: ReaderThemeOption,
    addedFonts: Map<String, FontFamily> = emptyMap(),
    content: @Composable () -> Unit,
) {
    val dark = theme == ReaderThemeOption.DARK
    val scheme = theme.colorScheme()
    ReaderSystemBars(dark)
    CompositionLocalProvider(
        LocalReaderColors provides if (dark) darkReaderColors else lightReaderColors,
        LocalContentColor provides scheme.onBackground,
        LocalReaderAddedFonts provides addedFonts,
    ) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
