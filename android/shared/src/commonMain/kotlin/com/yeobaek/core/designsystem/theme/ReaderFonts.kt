package com.yeobaek.core.designsystem.theme

import android.shared.generated.resources.Res
import android.shared.generated.resources.gowunbatang_regular
import android.shared.generated.resources.gowundodum_regular
import android.shared.generated.resources.iropkebatang_regular
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import com.yeobaek.core.readersettings.ReaderFont
import org.jetbrains.compose.resources.Font

internal val LocalReaderAddedFonts = staticCompositionLocalOf<Map<String, FontFamily>> { emptyMap() }

@Composable
fun readerFontFamily(font: ReaderFont): FontFamily = when (font) {
    ReaderFont.BuiltIn.SYSTEM -> FontFamily.Default
    ReaderFont.BuiltIn.RIDIBATANG -> YeobaekRidiBatang
    ReaderFont.BuiltIn.IROPKE_BATANG -> FontFamily(Font(Res.font.iropkebatang_regular))
    ReaderFont.BuiltIn.GOWUN_BATANG -> FontFamily(Font(Res.font.gowunbatang_regular))
    ReaderFont.BuiltIn.GOWUN_DODUM -> FontFamily(Font(Res.font.gowundodum_regular))
    is ReaderFont.Added -> LocalReaderAddedFonts.current[font.id] ?: readerFontFamily(ReaderFont.Default)
}
