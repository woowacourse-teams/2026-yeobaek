package com.yeobaek.feature.reader

import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import com.yeobaek.core.readersettings.ReaderLayout
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

@Stable
class ReaderListState(
    val listState: LazyListState,
) {
    var hasPositionedInitialPassage by mutableStateOf(false)
    internal var layoutRestoreRequest by mutableStateOf<LayoutRestoreRequest?>(null)
        private set
    internal var layoutRestoreOutcome by mutableStateOf("not_required")
        private set
    private val textLayouts = mutableStateMapOf<Long, PassageTextLayout>()
    private var nextRestoreId = 0L
    private var layoutAnchor: ReaderLayoutAnchor? = null

    fun savePositionBeforeLayoutChange(
        passages: LoadedPassages,
        currentLayout: ReaderLayout,
        targetLayout: ReaderLayout,
    ) {
        val anchor = layoutAnchor ?: firstVisibleAnchor(passages, currentLayout)
        layoutAnchor = anchor
        layoutRestoreRequest = anchor?.let {
            LayoutRestoreRequest(++nextRestoreId, it.position, targetLayout, it.showChapterTitle)
        }
        layoutRestoreOutcome = if (layoutRestoreRequest == null) "not_required" else "pending"
    }

    fun updateTextLayout(
        passageId: Long,
        layout: ReaderLayout,
        text: ReaderPassageText,
        result: TextLayoutResult,
        textTop: Int,
    ) {
        textLayouts[passageId] = PassageTextLayout(layout, result, text, textTop)
    }

    fun removeTextLayout(passageId: Long) {
        textLayouts.remove(passageId)
    }

    fun cancelLayoutRestore() {
        if (layoutRestoreRequest != null) layoutRestoreOutcome = "cancelled"
        layoutAnchor = null
        layoutRestoreRequest = null
    }

    internal fun finishSettingsSession() {
        layoutAnchor = null
    }

    private fun textLayoutFor(passage: PassageUiModel, layout: ReaderLayout): PassageTextLayout? =
        textLayouts[passage.passageId]?.takeIf {
            it.layout.hasSameTextMetrics(layout) &&
                it.text.matches(passage.sentences) &&
                it.result.layoutInput.text.text == it.text.text
        }

    internal fun lineTopFor(passage: PassageUiModel, request: LayoutRestoreRequest): Float? {
        val cached = textLayoutFor(passage, request.layout) ?: return null
        if (request.showChapterTitle) return 0f
        val offset = cached.text.displayOffsetOf(request.anchor) ?: return null
        return cached.textTop + cached.result.getLineTop(cached.result.getLineForOffset(offset))
    }

    internal fun finishLayoutRestore(request: LayoutRestoreRequest, outcome: String) {
        if (layoutRestoreRequest == request) {
            layoutRestoreOutcome = outcome
            layoutRestoreRequest = null
        }
    }

    internal fun hasVisibleText(passages: LoadedPassages, layout: ReaderLayout): Boolean =
        visiblePassageText(passages, layout).any()

    private fun firstVisibleAnchor(passages: LoadedPassages, layout: ReaderLayout): ReaderLayoutAnchor? =
        visiblePassageText(passages, layout).firstNotNullOfOrNull { visible ->
            visible.text.firstCharacterIn(visible.range.start, visible.range.end)?.let { position ->
                ReaderLayoutAnchor(position, visible.isChapterTitleVisible)
            }
        }

    fun visibleCommentedSentences(
        passages: LoadedPassages,
        layout: ReaderLayout,
    ): List<SentenceUiModel> = visiblePassageText(passages, layout)
        .flatMap { (passage, text, range) -> text.commentedSentencesIn(range, passage.sentences) }
        .toList()

    private fun visiblePassageText(
        passages: LoadedPassages,
        layout: ReaderLayout,
    ): Sequence<VisiblePassageText> = sequence {
        val viewport = listState.layoutInfo
        for (item in viewport.visibleItemsInfo) {
            val passage = passages.getOrNull(item.index)?.takeIf { it.passageId == item.key }
                ?: passages.findByItemKey(item.key)
                ?: continue
            val cached = textLayoutFor(passage, layout) ?: continue
            val range = cached.result.visibleTextRange(
                viewportStart = viewport.viewportStartOffset - item.offset - cached.textTop,
                viewportEnd = viewport.viewportEndOffset - item.offset - cached.textTop,
            ) ?: continue
            val isChapterTitleVisible = cached.textTop > 0 &&
                item.offset + cached.textTop > viewport.viewportStartOffset
            yield(VisiblePassageText(passage, cached.text, range, isChapterTitleVisible))
        }
    }
}

private fun TextLayoutResult.visibleTextRange(viewportStart: Int, viewportEnd: Int): TextRange? {
    if (lineCount == 0 || viewportStart >= viewportEnd) return null
    val first = getLineForVerticalPosition(viewportStart.toFloat())
    val last = getLineForVerticalPosition(viewportEnd.toFloat())
    val firstVisible = if (getLineBottom(first) <= viewportStart) first + 1 else first
    val lastVisible = if (getLineTop(last) >= viewportEnd) last - 1 else last
    if (firstVisible > lastVisible) return null
    return TextRange(getLineStart(firstVisible), getLineEnd(lastVisible, visibleEnd = true))
}

internal data class LayoutRestoreRequest(
    val id: Long,
    val anchor: ReaderTextPosition,
    val layout: ReaderLayout,
    val showChapterTitle: Boolean,
)

private data class ReaderLayoutAnchor(
    val position: ReaderTextPosition,
    val showChapterTitle: Boolean,
)

private data class PassageTextLayout(
    val layout: ReaderLayout,
    val result: TextLayoutResult,
    val text: ReaderPassageText,
    val textTop: Int,
)

private data class VisiblePassageText(
    val passage: PassageUiModel,
    val text: ReaderPassageText,
    val range: TextRange,
    val isChapterTitleVisible: Boolean,
)

@Composable
fun rememberReaderListState(
    uiState: ReaderUiState,
    actions: ReaderActions,
): ReaderListState {
    val listState = rememberLazyListState()
    val readerListState = rememberSaveable(
        listState,
        saver = Saver<ReaderListState, Boolean>(
            save = { it.hasPositionedInitialPassage },
            restore = { positioned ->
                ReaderListState(listState).apply { hasPositionedInitialPassage = positioned }
            },
        ),
    ) { ReaderListState(listState) }

    ScrollToInitialPassageEffect(
        state = readerListState,
        uiState = uiState,
        onPositionApplied = actions.onInitialPositionApplied,
    )
    ScrollToTargetPassageEffect(
        state = readerListState,
        uiState = uiState,
        onTargetPassageReached = actions.onTargetPassageReached,
        onTargetPassageNotFound = actions.onTargetPassageNotFound,
    )
    RestorePositionAfterLayoutChangeEffect(
        state = readerListState,
        uiState = uiState,
    )
    CancelLayoutRestoreOnDragEffect(readerListState)
    LaunchedEffect(uiState.mode) {
        if (uiState.mode != ReaderMode.Idle) {
            readerListState.cancelLayoutRestore()
        }
    }
    ReportVisiblePassageEffect(
        state = readerListState,
        uiState = uiState,
        onVisiblePassageChange = actions.onVisiblePassageChange,
    )
    LoadPassagesNearEdgesEffect(
        state = readerListState,
        onLoadPrevious = actions.onLoadPrevious,
        onLoadNext = actions.onLoadNext,
    )

    return readerListState
}

@Composable
private fun ScrollToInitialPassageEffect(
    state: ReaderListState,
    uiState: ReaderUiState,
    onPositionApplied: (Int?) -> Unit,
) {
    val currentOnPositionApplied by rememberUpdatedState(onPositionApplied)
    LaunchedEffect(
        uiState.passages,
        uiState.readingSequence,
        uiState.loadState,
    ) {
        if (!state.hasPositionedInitialPassage && uiState.loadState == ReaderLoadState.Success) {
            val readingPassageIndex = uiState.passages.indexOfSequence(uiState.readingSequence)
            if (readingPassageIndex >= 0) {
                state.listState.scrollToItem(readingPassageIndex)
            }
            withFrameNanos { }
            val target = uiState.passages.getOrNull(readingPassageIndex)
            val visible = state.listState.layoutInfo.visibleItemsInfo
            val appliedSequence = if (target != null && visible.any { it.key == target.passageId }) {
                target.sequence
            } else {
                visible.firstNotNullOfOrNull { uiState.passages.findByItemKey(it.key)?.sequence }
            }
            state.hasPositionedInitialPassage = true
            currentOnPositionApplied(appliedSequence)
        }
    }
}

@Composable
private fun ScrollToTargetPassageEffect(
    state: ReaderListState,
    uiState: ReaderUiState,
    onTargetPassageReached: (PassageUiModel) -> Unit,
    onTargetPassageNotFound: (Int) -> Unit,
) {
    val currentOnTargetPassageReached by rememberUpdatedState(onTargetPassageReached)
    val currentOnTargetPassageNotFound by rememberUpdatedState(onTargetPassageNotFound)
    val loadedTargetSequence = (uiState.mode as? ReaderMode.MovingTo)
        ?.takeIf { movingTo -> movingTo.isTargetLoaded }
        ?.targetSequence

    LaunchedEffect(
        loadedTargetSequence,
        uiState.passages,
    ) {
        val targetSequence = loadedTargetSequence ?: return@LaunchedEffect
        val targetIndex = uiState.passages.indexOfSequence(targetSequence)
        if (targetIndex < 0) {
            currentOnTargetPassageNotFound(targetSequence)
            return@LaunchedEffect
        }

        state.listState.scrollToItem(targetIndex)
        uiState.passages.getOrNull(targetIndex)?.let(currentOnTargetPassageReached)
    }
}

@Composable
private fun RestorePositionAfterLayoutChangeEffect(
    state: ReaderListState,
    uiState: ReaderUiState,
) {
    val currentUiState by rememberUpdatedState(uiState)
    val request = state.layoutRestoreRequest
    val targetPassageId = request?.let { restoreRequest ->
        uiState.passages.items.firstOrNull { passage ->
            passage.sentences.any { sentence -> sentence.sentenceId == restoreRequest.anchor.sentenceId }
        }?.passageId
    }

    LaunchedEffect(request, uiState.layout, uiState.mode, targetPassageId) {
        if (request == null) return@LaunchedEffect
        var outcome = "failed"
        try {
            if (request.layout != uiState.layout) return@LaunchedEffect
            if (uiState.mode != ReaderMode.Idle || targetPassageId == null) return@LaunchedEffect
            val passageIndex = currentUiState.passages.indexOfPassageId(targetPassageId)
            if (passageIndex < 0) return@LaunchedEffect

            if (state.layoutRestoreRequest != request) return@LaunchedEffect
            // Remeasure list padding and paragraph gaps even when the text layout can be reused.
            state.listState.scrollToItem(passageIndex)
            val lineTop = snapshotFlow {
                currentUiState.passages.findByPassageId(targetPassageId)?.let { state.lineTopFor(it, request) }
            }.filterNotNull().first()
            if (state.layoutRestoreRequest != request) return@LaunchedEffect
            val index = currentUiState.passages.indexOfPassageId(targetPassageId)
            if (index < 0) return@LaunchedEffect
            val scrollOffset = if (index == 0 && lineTop == 0f) {
                0
            } else {
                (lineTop - state.listState.layoutInfo.viewportStartOffset).roundToInt()
            }
            state.listState.scrollToItem(index, scrollOffset)
            outcome = if (state.listState.firstVisibleItemIndex == index &&
                state.listState.firstVisibleItemScrollOffset == scrollOffset.coerceAtLeast(0)
            ) {
                "preserved"
            } else {
                "clamped"
            }
        } catch (cancelled: CancellationException) {
            outcome = "cancelled"
            throw cancelled
        } finally {
            state.finishLayoutRestore(request, outcome)
        }
    }
}

@Composable
private fun CancelLayoutRestoreOnDragEffect(state: ReaderListState) {
    LaunchedEffect(state.listState) {
        state.listState.interactionSource.interactions.collect { interaction ->
            if (interaction is DragInteraction.Start) state.cancelLayoutRestore()
        }
    }
}

@Composable
private fun ReportVisiblePassageEffect(
    state: ReaderListState,
    uiState: ReaderUiState,
    onVisiblePassageChange: (PassageUiModel) -> Unit,
) {
    val currentUiState by rememberUpdatedState(uiState)
    val currentOnVisiblePassageChange by rememberUpdatedState(onVisiblePassageChange)

    LaunchedEffect(state.hasPositionedInitialPassage, state.listState) {
        if (!state.hasPositionedInitialPassage) return@LaunchedEffect

        var hasUserScrolled = false
        snapshotFlow {
            val latestUiState = currentUiState
            val passage = readingPassage(state.listState, latestUiState)

            val suppressReporting = state.layoutRestoreRequest != null ||
                latestUiState.isTextSettingMenuExpanded ||
                latestUiState.mode != ReaderMode.Idle

            Triple(passage, suppressReporting, state.listState.isScrollInProgress)
        }.distinctUntilChanged().collect { (passage, suppressReporting, isScrolling) ->
            if (suppressReporting) {
                hasUserScrolled = false
                return@collect
            }
            if (isScrolling) hasUserScrolled = true
            if (hasUserScrolled && passage != null) {
                currentOnVisiblePassageChange(passage)
            }
        }
    }
}

private fun readingPassage(
    listState: LazyListState,
    uiState: ReaderUiState,
): PassageUiModel? {
    val layoutInfo = listState.layoutInfo
    val firstVisibleItem = layoutInfo.visibleItemsInfo.firstOrNull()
    val firstVisiblePassage = firstVisibleItem?.let { item ->
        uiState.passages.findByItemKey(item.key)
    }
    val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()
    val lastVisiblePassage = lastVisibleItem?.let { item ->
        uiState.passages.findByItemKey(item.key)
    }
    val isLastPassageFullyVisible = lastVisibleItem != null &&
        lastVisiblePassage?.sequence == uiState.totalPassageCount &&
        lastVisibleItem.offset + lastVisibleItem.size <= layoutInfo.viewportEndOffset

    return if (isLastPassageFullyVisible) {
        lastVisiblePassage
    } else {
        firstVisiblePassage
    }
}

@Composable
private fun LoadPassagesNearEdgesEffect(
    state: ReaderListState,
    onLoadPrevious: () -> Unit,
    onLoadNext: () -> Unit,
) {
    val currentOnLoadPrevious by rememberUpdatedState(onLoadPrevious)
    val currentOnLoadNext by rememberUpdatedState(onLoadNext)

    LaunchedEffect(state.listState) {
        snapshotFlow {
            val visibleItems = state.listState.layoutInfo.visibleItemsInfo
            if (visibleItems.isEmpty()) {
                false to false
            } else {
                val lastItemIndex = state.listState.layoutInfo.totalItemsCount - 1
                val isNearStart = visibleItems.first().index <= PAGINATION_THRESHOLD
                val isNearEnd = visibleItems.last().index >= lastItemIndex - PAGINATION_THRESHOLD
                isNearStart to isNearEnd
            }
        }.distinctUntilChanged().collect { (isNearStart, isNearEnd) ->
            if (!state.hasPositionedInitialPassage) return@collect

            if (isNearStart) currentOnLoadPrevious()
            if (isNearEnd) currentOnLoadNext()
        }
    }
}

private fun LoadedPassages.findByItemKey(key: Any): PassageUiModel? =
    (key as? Long)?.let(::findByPassageId)

private const val PAGINATION_THRESHOLD = 5
