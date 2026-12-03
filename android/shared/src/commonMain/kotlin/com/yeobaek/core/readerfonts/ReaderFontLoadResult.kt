package com.yeobaek.core.readerfonts

import androidx.compose.ui.text.font.FontFamily

sealed interface ReaderFontLoadResult {
    data class Loaded(val family: FontFamily) : ReaderFontLoadResult
    data object Missing : ReaderFontLoadResult
    data object Invalid : ReaderFontLoadResult
    data object ReadFailed : ReaderFontLoadResult
}
