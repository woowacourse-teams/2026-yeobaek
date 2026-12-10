package com.yeobaek.core.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.coroutines.resume
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.Foundation.NSURL
import platform.UIKit.UIApplication

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberExternalLinkOpener(): ExternalLinkOpener = remember {
    ExternalLinkOpener { value ->
        val url = NSURL.URLWithString(value) ?: return@ExternalLinkOpener false
        if (url.scheme?.lowercase() != "https") return@ExternalLinkOpener false
        suspendCancellableCoroutine { continuation ->
            UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any?>()) { opened ->
                if (continuation.isActive) continuation.resume(opened)
            }
        }
    }
}
