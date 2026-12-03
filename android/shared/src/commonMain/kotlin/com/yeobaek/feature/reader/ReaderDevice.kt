package com.yeobaek.feature.reader

import androidx.compose.runtime.Composable

internal data class ReaderDevice(val platform: String, val type: String)

@Composable
internal expect fun readerDevice(): ReaderDevice

@Composable
internal expect fun rememberReaderConfigurationChangeCheck(): () -> Boolean
