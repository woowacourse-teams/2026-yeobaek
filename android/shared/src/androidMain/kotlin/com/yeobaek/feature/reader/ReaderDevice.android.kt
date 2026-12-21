package com.yeobaek.feature.reader

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

@Composable
internal actual fun readerDevice() = ReaderDevice(
    platform = "android",
    type = if (LocalConfiguration.current.smallestScreenWidthDp >= 600) "tablet" else "phone",
)

@Composable
internal actual fun rememberReaderConfigurationChangeCheck(): () -> Boolean {
    val context = LocalContext.current
    return remember(context) {
        val activity = generateSequence(context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>().firstOrNull()
        val check: () -> Boolean = { activity?.isChangingConfigurations == true }
        check
    }
}
