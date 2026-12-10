package com.yeobaek.core.readersettings

internal fun ReaderFont.isReady(loadedAddedFontIds: Set<String>): Boolean = when (this) {
    is ReaderFont.BuiltIn -> true
    is ReaderFont.Added -> id in loadedAddedFontIds
}
