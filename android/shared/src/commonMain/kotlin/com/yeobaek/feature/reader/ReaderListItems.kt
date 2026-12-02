package com.yeobaek.feature.reader

internal const val READER_COVER_ITEM_KEY = "reader-cover"

internal val ReaderUiState.hasCoverItem: Boolean
    get() = !coverImageUrl.isNullOrBlank() && passages.firstSequence == FIRST_PASSAGE_SEQUENCE

internal fun ReaderUiState.itemIndexForPassage(passageIndex: Int): Int =
    if (passageIndex < 0) passageIndex else passageIndex + if (hasCoverItem) 1 else 0
