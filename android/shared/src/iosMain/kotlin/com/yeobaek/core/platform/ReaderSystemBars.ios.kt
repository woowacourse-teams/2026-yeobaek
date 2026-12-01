package com.yeobaek.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.uikit.LocalUIViewController
import platform.UIKit.UIUserInterfaceStyle

@Composable
internal actual fun ReaderSystemBars(dark: Boolean) {
    val controller = LocalUIViewController.current
    DisposableEffect(controller, dark) {
        val root = controller.view.window?.rootViewController ?: controller
        val previous = root.overrideUserInterfaceStyle
        root.overrideUserInterfaceStyle = if (dark) {
            UIUserInterfaceStyle.UIUserInterfaceStyleDark
        } else {
            UIUserInterfaceStyle.UIUserInterfaceStyleLight
        }
        root.setNeedsStatusBarAppearanceUpdate()
        onDispose {
            root.overrideUserInterfaceStyle = previous
            root.setNeedsStatusBarAppearanceUpdate()
        }
    }
}
