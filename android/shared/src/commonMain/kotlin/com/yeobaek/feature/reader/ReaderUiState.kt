package com.yeobaek.feature.reader

import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.readersettings.ReaderLayout
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.layout
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.CommentedSentencesUiModel
import com.yeobaek.feature.reader.model.LoadedPassages

data class ReaderUiState(
    val title: String = "",
    val author: String = "",
    val chapters: List<ChapterUiModel> = emptyList(),
    val passages: LoadedPassages = LoadedPassages(),
    val readingSequence: Int = 0,
    val totalPassageCount: Int = 0,
    val readerSettings: ReaderSettings = ReaderSettings(),
    val loadState: ReaderLoadState = ReaderLoadState.Loading,
    val isLoadingMorePassages: Boolean = false,
    val passageError: PassageLoadError? = null,
    val mode: ReaderMode = ReaderMode.Idle,
    val isTableOfContentsVisible: Boolean = false,
    val isTextSettingMenuExpanded: Boolean = false,
    val isCommentCollectionsVisible: Boolean = false,
    val isNewComment: Boolean = false,
    val commentCollectionFilter: CommentedSentenceFilter = CommentedSentenceFilter.ALL,
    val commentedSentences: CommentedSentencesUiModel = CommentedSentencesUiModel(),
    val commentedSentenceMode: CommentedSentenceMode = CommentedSentenceMode.None,
    val returnPassageSequence: Int? = null,
) {
    val fontSize: Int get() = readerSettings.fontSize
    val layout: ReaderLayout get() = readerSettings.layout

    val readingProgress: Float
        get() = sequenceToProgress(
            sequence = readingSequence,
            totalPassageCount = totalPassageCount,
        )

    val displayProgress: Float
        get() = when (val currentMode = mode) {
            ReaderMode.Idle -> readingProgress

            is ReaderMode.SelectingProgress -> currentMode.progress

            is ReaderMode.MovingTo -> sequenceToProgress(
                sequence = currentMode.targetSequence,
                totalPassageCount = totalPassageCount,
            )
        }

    val returnProgress: Float?
        get() = returnPassageSequence?.let { sequence ->
            sequenceToProgress(
                sequence = sequence,
                totalPassageCount = totalPassageCount,
            )
        }
}

sealed interface ReaderLoadState {
    data object Loading : ReaderLoadState

    data object Success : ReaderLoadState

    data class Failed(
        val message: String,
        val recovery: ApiRecovery = ApiRecovery.RETRY,
    ) : ReaderLoadState
}

sealed interface ReaderMode {
    data object Idle : ReaderMode

    data class SelectingProgress(
        val progress: Float,
    ) : ReaderMode

    data class MovingTo(
        val targetSequence: Int,
        val isTargetLoaded: Boolean,
    ) : ReaderMode
}

sealed interface CommentedSentenceMode {
    data object Loading : CommentedSentenceMode
    data object None : CommentedSentenceMode
    data object Exists : CommentedSentenceMode
    data class Failed(
        val message: String,
        val recovery: ApiRecovery = ApiRecovery.RETRY,
    ) : CommentedSentenceMode
}

sealed interface PassageLoadRequest {
    data object Previous : PassageLoadRequest
    data object Next : PassageLoadRequest
    data class Seek(val sequence: Int, val isReturn: Boolean) : PassageLoadRequest
}

data class PassageLoadError(val request: PassageLoadRequest, val error: ApiErrorUi)
