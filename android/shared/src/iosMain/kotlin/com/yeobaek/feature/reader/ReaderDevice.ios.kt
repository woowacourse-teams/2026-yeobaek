package com.yeobaek.feature.reader

import androidx.compose.runtime.Composable
import platform.UIKit.UIDevice
import platform.UIKit.UIUserInterfaceIdiomPad

@Composable
internal actual fun readerDevice() = ReaderDevice(
    platform = "ios",
    type = if (UIDevice.currentDevice.userInterfaceIdiom == UIUserInterfaceIdiomPad) "tablet" else "phone",
)

@Composable
internal actual fun rememberReaderConfigurationChangeCheck(): () -> Boolean = { false }
