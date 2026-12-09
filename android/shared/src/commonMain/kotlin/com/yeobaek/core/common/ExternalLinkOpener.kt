package com.yeobaek.core.common

import androidx.compose.runtime.Composable

fun interface ExternalLinkOpener {
    suspend fun open(url: String): Boolean
}

@Composable
expect fun rememberExternalLinkOpener(): ExternalLinkOpener
