package com.yeobaek.feature.reader

import android.shared.generated.resources.Res
import android.shared.generated.resources.reader_bars_hide
import android.shared.generated.resources.reader_bars_show
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.yeobaek.core.analytics.CommentCollectionAction
import com.yeobaek.core.analytics.CommentPanelAction
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.analytics.CommentSentenceRevealTrigger
import com.yeobaek.core.analytics.CommentSheetSource
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.isLandscape
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.platform.PlatformBackHandler
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readerfonts.ReaderFontLoadResult
import com.yeobaek.core.readerfonts.rememberReaderFontLibrary
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderLayout
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.core.readersettings.isReady
import com.yeobaek.core.readersettings.layout
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.feature.reader.component.CommentBottomSheet
import com.yeobaek.feature.reader.component.CommentCollectionContents
import com.yeobaek.feature.reader.component.DeleteCommentDialog
import com.yeobaek.feature.reader.component.PassageItem
import com.yeobaek.feature.reader.component.ReaderChapterTitle
import com.yeobaek.feature.reader.component.ReaderCommentPanel
import com.yeobaek.feature.reader.component.ReaderCommentPanelReopenButton
import com.yeobaek.feature.reader.component.ReaderFontReadErrorNotice
import com.yeobaek.feature.reader.component.ReaderProgressBar
import com.yeobaek.feature.reader.component.ReaderReturnButton
import com.yeobaek.feature.reader.component.ReaderSettingsDialog
import com.yeobaek.feature.reader.component.ReaderSettingsDialogActions
import com.yeobaek.feature.reader.component.ReaderSettingsDialogState
import com.yeobaek.feature.reader.component.ReaderTableOfContents
import com.yeobaek.feature.reader.component.ReaderTopBar
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.CommentedSentenceUiModel
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource
import com.yeobaek.core.designsystem.theme.ReaderTheme as ReaderAppearanceTheme

private val ReaderHorizontalPadding = 36.dp

@Composable
fun ReaderScreen(
    uiState: ReaderUiState,
    commentSheet: CommentSheetUiState?,
    actions: ReaderActions,
    commentSheetActions: CommentSheetActions,
    isCommentLikeEnabled: Boolean,
    modifier: Modifier = Modifier,
    panelThreads: Map<Long, ReaderPanelThread> = emptyMap(),
    panelLikeError: String? = null,
    progressSaveError: String? = null,
    readingSessionId: String? = null,
    fontLibrary: ReaderFontLibrary = rememberReaderFontLibrary(),
    telemetry: ReaderTelemetry? = null,
    settingsDialogState: ReaderSettingsDialogState? = null,
    waitingAiQuestionIds: Set<Long> = emptySet(),
    aiQuestionRetry: AiQuestionRetryUiState = AiQuestionRetryUiState(),
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val foreground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    val device = readerDevice()
    val landscape = isLandscape()
    val onTelemetryTick by rememberUpdatedState(actions.onTelemetryTick)
    LaunchedEffect(lifecycle, telemetry) {
        if (telemetry != null) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    onTelemetryTick()
                    delay(1_000)
                }
            }
        }
    }
    val fonts by fontLibrary.state.collectAsState()
    val selectedFont = uiState.readerSettings.font
    var fontLoadResult by remember(selectedFont, fontLibrary) { mutableStateOf<ReaderFontLoadResult?>(null) }
    var fontRetry by remember(selectedFont, fontLibrary) { mutableIntStateOf(0) }
    var isRetryingFont by remember(selectedFont, fontLibrary) { mutableStateOf(false) }
    val temporaryFontReadFailure = fontLoadResult == ReaderFontLoadResult.ReadFailed
    val displayedUiState = if (temporaryFontReadFailure) {
        uiState.copy(readerSettings = uiState.readerSettings.copy(font = ReaderFont.Default))
    } else {
        uiState
    }
    var displayedFamily by remember(selectedFont, fontLibrary) { mutableStateOf<FontFamily?>(null) }
    val loadedFamily = (selectedFont as? ReaderFont.Added)?.let { fonts.families[it.id] }
    SideEffect { if (loadedFamily != null) displayedFamily = loadedFamily }
    // Keep the current layout until deleting the selected font switches settings to the default font.
    val displayedFonts = if (selectedFont is ReaderFont.Added && loadedFamily == null) {
        displayedFamily?.let { fonts.families + (selectedFont.id to it) } ?: fonts.families
    } else {
        fonts.families
    }
    val fontReady = displayedUiState.readerSettings.font.isReady(displayedFonts.keys)
    val readerLoadState = if (fontReady) uiState.loadState else ReaderLoadState.Loading
    LaunchedEffect(fontLibrary) { fontLibrary.initialize() }
    ReaderAppearanceTheme(uiState.readerSettings.theme, addedFonts = displayedFonts) {
        if (progressSaveError != null) {
            AlertDialog(
                onDismissRequest = actions.onProgressSaveErrorDismiss,
                text = { Text(progressSaveError) },
                confirmButton = {
                    TextButton(onClick = actions.onProgressSaveErrorDismiss) { Text("확인") }
                },
            )
        }
        var areBarsVisible by rememberSaveable { mutableStateOf(true) }
        val commentPanelBarVisibility by animateFloatAsState(
            targetValue = if (areBarsVisible) 1f else 0f,
            animationSpec = tween(250),
            label = "CommentPanelBarVisibility",
        )
        val density = LocalDensity.current
        var topBarHeightPx by rememberSaveable { mutableIntStateOf(0) }
        var bottomBarHeightPx by rememberSaveable { mutableIntStateOf(0) }
        val topBarHeight = with(density) { topBarHeightPx.toDp() }
        val bottomBarHeight = with(density) { bottomBarHeightPx.toDp() }
        var isCommentPanelCollapsed by rememberSaveable { mutableStateOf(false) }
        val canShowCommentPanel = isLandscape() && readerLoadState == ReaderLoadState.Success
        val showCommentPanel = canShowCommentPanel && !isCommentPanelCollapsed
        val visibleThread = commentSheet?.takeUnless { it.isPanelDeleteOnly }
        val panelThread = visibleThread?.takeIf {
            canShowCommentPanel && it.source != CommentSheetSource.COMMENT_COLLECTION
        }
        val modalThread = visibleThread?.takeIf { panelThread == null && !it.openedInPanel }
        val isReaderOverlayVisible = uiState.isTableOfContentsVisible || uiState.isCommentCollectionsVisible
        val panelThreadToRecord = panelThread?.takeUnless { it.openedInPanel }?.sentenceId
        val notificationSentenceToReveal = panelThread?.takeIf {
            it.source == CommentSheetSource.NOTIFICATION && it.scrollToLatestPending
        }?.sentenceId
        LaunchedEffect(panelThreadToRecord) {
            panelThreadToRecord?.let(actions.onPanelThreadShown)
        }
        LaunchedEffect(notificationSentenceToReveal) {
            if (notificationSentenceToReveal != null && isCommentPanelCollapsed) {
                isCommentPanelCollapsed = false
                actions.onPanelToggled(CommentPanelAction.REOPEN)
            }
        }

        PlatformBackHandler(
            onBack = {
                when {
                    uiState.isTextSettingMenuExpanded -> {
                        telemetry?.settingsCloseReason = "reader_back"
                        actions.onTextSettingDismiss()
                    }

                    commentSheet?.deletingCommentId != null -> commentSheetActions.onDeleteCancel()

                    modalThread != null -> commentSheetActions.onDismiss()

                    uiState.isCommentCollectionsVisible -> actions.onCommentCollectionsDismiss()

                    uiState.isTableOfContentsVisible -> actions.onTableOfContentsDismiss()

                    showCommentPanel && panelThread != null -> commentSheetActions.onDismiss()

                    else -> actions.onBackClick()
                }
            },
        )

        val readerListState = rememberReaderListState(
            uiState = if (fontReady) displayedUiState else displayedUiState.copy(loadState = ReaderLoadState.Loading),
            actions = actions,
        )
        val currentDisplayedUiState by rememberUpdatedState(displayedUiState)
        fun prepareLayoutChange(target: ReaderSettings) {
            val displayed = currentDisplayedUiState
            if (target.layout != displayed.layout || readerListState.layoutRestoreRequest != null) {
                readerListState.savePositionBeforeLayoutChange(displayed.passages, displayed.layout, target.layout)
            }
        }
        val currentSettings by rememberUpdatedState(uiState.readerSettings)
        val currentOnFontFallback by rememberUpdatedState(actions.onReaderFontFallback)
        LaunchedEffect(fontLibrary, selectedFont, fontRetry) {
            if (selectedFont !is ReaderFont.Added) return@LaunchedEffect
            isRetryingFont = true
            try {
                when (val result = fontLibrary.load(selectedFont)) {
                    is ReaderFontLoadResult.Loaded -> {
                        val recovering = fontLoadResult == ReaderFontLoadResult.ReadFailed
                        if (recovering) prepareLayoutChange(currentSettings)
                        fontLoadResult = result
                        if (recovering) {
                            snapshotFlow { readerListState.layoutRestoreRequest }.first { it == null }
                            if (!currentDisplayedUiState.isTextSettingMenuExpanded) {
                                readerListState.finishSettingsSession()
                            }
                        }
                    }

                    ReaderFontLoadResult.Missing, ReaderFontLoadResult.Invalid -> {
                        telemetry?.fallbackReason =
                            if (result == ReaderFontLoadResult.Missing) "missing_font" else "invalid_font"
                        currentOnFontFallback(::prepareLayoutChange)
                    }

                    ReaderFontLoadResult.ReadFailed -> fontLoadResult = result
                }
            } finally {
                isRetryingFont = false
            }
        }
        val layoutReady = readerListState.hasPositionedInitialPassage && readerListState.layoutRestoreRequest == null
        SideEffect {
            telemetry?.surface(
                ReaderSurface(
                    dataState = when (uiState.loadState) {
                        ReaderLoadState.Loading -> "loading"
                        ReaderLoadState.Success -> "success"
                        is ReaderLoadState.Failed -> "failed"
                    },
                    fontReady = fontReady, layoutReady = layoutReady,
                    displayedFont = displayedUiState.readerSettings.font,
                    fontReadFailed = temporaryFontReadFailure,
                    hasContents = uiState.totalPassageCount > 0,
                    settingsVisible = uiState.isTextSettingMenuExpanded,
                    contentsOverlay = isReaderOverlayVisible || progressSaveError != null,
                    modalCommentsVisible = modalThread != null,
                    panelVisible = showCommentPanel, barsVisible = areBarsVisible,
                    orientation = if (landscape) "landscape" else "portrait",
                    platform = device.platform, deviceType = device.type,
                ),
            )
        }
        val contentsUnobstructed = !uiState.isTextSettingMenuExpanded &&
            !isReaderOverlayVisible &&
            modalThread == null &&
            progressSaveError == null
        LaunchedEffect(
            telemetry,
            readingSessionId,
            telemetry?.rendering?.pendingId,
            displayedUiState.readerSettings,
            readerLoadState,
            foreground,
            contentsUnobstructed,
            telemetry?.externalUiVisible,
        ) {
            if (telemetry != null && foreground && readerLoadState == ReaderLoadState.Success) {
                snapshotFlow {
                    readerListState.hasPositionedInitialPassage &&
                        readerListState.layoutRestoreRequest == null &&
                        readerListState.hasVisibleText(uiState.passages, displayedUiState.layout)
                }.first { it }
                withFrameNanos { }
                telemetry.rendered(displayedUiState.readerSettings, readerListState.layoutRestoreOutcome)
            }
        }
        val commentPanelListState = rememberLazyListState()
        val visibleCommentedSentences = if (showCommentPanel) {
            rememberVisibleCommentedSentences(readerListState, displayedUiState)
        } else {
            emptyList()
        }
        val sentencesToLoad = if (modalThread == null && !isReaderOverlayVisible) {
            visibleCommentedSentences.filterNot { it.sentenceId == panelThread?.sentenceId }
        } else {
            emptyList()
        }
        LaunchedEffect(sentencesToLoad) {
            actions.onVisibleCommentSentencesChange(sentencesToLoad)
        }

        if (uiState.isTextSettingMenuExpanded) {
            DisposableEffect(readerListState) {
                onDispose { readerListState.finishSettingsSession() }
            }
            ReaderSettingsDialog(
                settings = uiState.readerSettings,
                fontLibrary = fontLibrary,
                telemetry = telemetry,
                dialogState = settingsDialogState,
                actions = ReaderSettingsDialogActions(
                    onSettingChange = { setting, value ->
                        actions.onReaderSettingChange(setting, value, ::prepareLayoutChange)
                    },
                    onThemeChange = actions.onReaderThemeChange,
                    onFontChange = { font ->
                        actions.onReaderFontChange(font, ::prepareLayoutChange)
                        if (font == selectedFont && fontLoadResult == ReaderFontLoadResult.ReadFailed) fontRetry++
                    },
                    onSelectedFontRemoved = {
                        telemetry?.fallbackReason = "deleted_current_font"
                        actions.onReaderFontFallback(::prepareLayoutChange)
                    },
                    onReset = {
                        prepareLayoutChange(ReaderSettings())
                        actions.onReaderSettingsReset()
                    },
                    onDismiss = actions.onTextSettingDismiss,
                    onAdjustmentFinished = actions.onReaderSettingFinished,
                ),
            )
        }

        Box(
            modifier = modifier.fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .clipToBounds(),
        ) {
            when (val loadState = readerLoadState) {
                ReaderLoadState.Loading -> ReaderLoading(
                    modifier = Modifier.padding(top = topBarHeight, bottom = bottomBarHeight),
                )

                is ReaderLoadState.Failed -> ReaderLoadError(
                    error = loadState.error,
                    onRetry = actions.onRetryReader,
                    onBack = actions.onBackClick,
                    modifier = Modifier.padding(top = topBarHeight, bottom = bottomBarHeight),
                )

                ReaderLoadState.Success -> BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val panelWidth = minOf(maxWidth / 3, 352.dp)
                    val showReopenButton = canShowCommentPanel && isCommentPanelCollapsed
                    Row(modifier = Modifier.fillMaxSize()) {
                        ReaderContent(
                            passages = uiState.passages.items,
                            chapters = uiState.chapters,
                            layout = displayedUiState.layout,
                            readerListState = readerListState,
                            contentPadding = PaddingValues(
                                start = displayedUiState.layout.horizontalMargin.dp,
                                top = topBarHeight + if (showReopenButton) 32.dp else 0.dp,
                                end = displayedUiState.layout.horizontalMargin.dp,
                                bottom = bottomBarHeight + if (showReopenButton) 32.dp else 0.dp,
                            ),
                            onBlankSpaceClick = { trigger, region ->
                                telemetry?.barsToggled(!areBarsVisible, trigger, region)
                                areBarsVisible = !areBarsVisible
                            },
                            toggleBarsLabel = stringResource(
                                if (areBarsVisible) Res.string.reader_bars_hide else Res.string.reader_bars_show,
                            ),
                            onSentenceClick = { sentence ->
                                if (showReopenButton) {
                                    isCommentPanelCollapsed = false
                                    actions.onPanelToggled(CommentPanelAction.REOPEN)
                                }
                                if (panelThread.canOpenSentence(sentence.sentenceId)) {
                                    if (canShowCommentPanel) {
                                        actions.onPanelThreadOpen(sentence)
                                    } else {
                                        actions.onSentenceClick(sentence)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        if (showCommentPanel) {
                            ReaderCommentPanel(
                                layout = displayedUiState.layout,
                                sentences = panelSentences(
                                    visibleCommentedSentences,
                                    panelThread,
                                    uiState.passages,
                                ),
                                previews = panelThreads,
                                thread = panelThread,
                                listState = commentPanelListState,
                                actions = commentSheetActions,
                                onClose = {
                                    isCommentPanelCollapsed = true
                                    actions.onPanelToggled(CommentPanelAction.CLOSE)
                                },
                                onWriteComment = { sentence ->
                                    if (panelThread.canOpenSentence(sentence.sentenceId)) {
                                        actions.onPanelThreadOpen(sentence)
                                        commentSheetActions.onComposeStarted(
                                            sentence.sentenceId,
                                            CommentPresentation.SIDE_PANEL,
                                        )
                                    }
                                },
                                onPreviewRetry = actions.onPanelThreadRetry,
                                onCommentAction = { sentence, commentId, action ->
                                    if (panelThread.canOpenSentence(sentence.sentenceId)) {
                                        actions.onPanelCommentAction(sentence, commentId, action)
                                    }
                                },
                                onPanelLike = actions.onPanelLike,
                                panelLikeError = panelLikeError,
                                onPanelLikeErrorConsumed = actions.onPanelLikeErrorConsumed,
                                isLikeEnabled = isCommentLikeEnabled,
                                waitingAiQuestionIds = waitingAiQuestionIds,
                                aiQuestionRetry = aiQuestionRetry,
                                isThreadVisible = !isReaderOverlayVisible,
                                readingSessionId = readingSessionId.takeUnless {
                                    modalThread != null || commentSheet?.deletingCommentId != null
                                },
                                onContentsShown = actions.onPanelContentsShown,
                                modifier = Modifier.width(panelWidth).fillMaxHeight()
                                    .padding(
                                        top = topBarHeight * commentPanelBarVisibility,
                                        bottom = bottomBarHeight * commentPanelBarVisibility,
                                    ),
                            )
                        }
                    }
                    if (showReopenButton) {
                        ReaderCommentPanelReopenButton(
                            onClick = {
                                isCommentPanelCollapsed = false
                                actions.onPanelToggled(CommentPanelAction.REOPEN)
                            },
                            modifier = Modifier.align(Alignment.TopEnd)
                                .padding(top = topBarHeight + 24.dp)
                                .width(ReaderHorizontalPadding),
                        )
                    }
                }
            }

            ReaderBar(
                visible = areBarsVisible,
                isTopBar = true,
                modifier = Modifier.align(Alignment.TopCenter),
            ) {
                ReaderTopBar(
                    title = uiState.title,
                    font = displayedUiState.readerSettings.font,
                    author = uiState.author,
                    newCommentCount = uiState.newCommentCount,
                    onBackClick = actions.onBackClick,
                    onTableOfContentsClick = actions.onTableOfContentsClick,
                    onTextSettingClick = actions.onTextSettingClick,
                    onCommentCollectionsClick = actions.onCommentCollectionsClick,
                    modifier = Modifier.onSizeChanged { size ->
                        topBarHeightPx = size.height
                    },
                    windowInsets = WindowInsets(0, 0, 0, 0),
                )
            }
            if (readerLoadState == ReaderLoadState.Success) {
                ReaderBar(
                    visible = areBarsVisible,
                    isTopBar = false,
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    ReaderProgressBar(
                        progress = uiState.displayProgress,
                        onProgressChange = actions.onProgressChange,
                        onProgressChangeFinished = actions.onProgressChangeFinished,
                        modifier = Modifier.background(MaterialTheme.colorScheme.background)
                            .onSizeChanged { size ->
                                bottomBarHeightPx = size.height
                            },
                    )
                }
            }

            if (uiState.returnPassageSequence != null && uiState.mode == ReaderMode.Idle) {
                if (modalThread == null && !isReaderOverlayVisible) {
                    LaunchedEffect(uiState.returnPassageSequence) { actions.onReturnButtonShown() }
                }
                ReaderReturnButton(
                    onClick = actions.onReturnToPreviousReadingPosition,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 20.dp, bottom = 72.dp)
                        .zIndex(1f),
                )
            }

            if (temporaryFontReadFailure && modalThread == null && !isReaderOverlayVisible) {
                ReaderFontReadErrorNotice(
                    retrying = isRetryingFont,
                    onRetry = { fontRetry++ },
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = bottomBarHeight + 12.dp)
                        .zIndex(1f),
                )
            }

            uiState.passageError?.takeIf { modalThread == null && !isReaderOverlayVisible }?.let { failure ->
                Surface(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = bottomBarHeight + 12.dp)
                        .zIndex(1f),
                    shape = MaterialTheme.shapes.medium,
                    tonalElevation = 6.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            failure.error.message,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        val retry = failure.error.canRetry
                        TextButton(onClick = if (retry) actions.onRetryPassageLoad else actions.onBackClick) {
                            Text(if (retry) "다시 시도" else "돌아가기")
                        }
                    }
                }
            }

            if (uiState.isTableOfContentsVisible) {
                ReaderTableOfContents(
                    chapters = uiState.chapters,
                    font = displayedUiState.readerSettings.font,
                    readingPassageSequence = uiState.readingSequence,
                    onDismissRequest = actions.onTableOfContentsDismiss,
                    onChapterClick = actions.onChapterClick,
                )
            }

            if (uiState.isCommentCollectionsVisible) {
                CommentCollectionContents(
                    commentedSentences = uiState.commentedSentences,
                    mode = uiState.commentedSentenceMode,
                    selectedFilter = uiState.commentCollectionFilter,
                    onFilterSelected = actions.onCommentCollectionFilterSelected,
                    onShowAll = actions.onShowAllComments,
                    onSpoilerExposure = actions.onSpoilerExposure,
                    onCommentCardClick = actions.onCommentCardClick,
                    onSentenceReveal = actions.onCommentSentenceReveal,
                    onRetry = actions.onCommentCollectionsRetry,
                    onDismissRequest = actions.onCommentCollectionsDismiss,
                    modifier = Modifier.zIndex(2f),
                )
            }
        }

        if (modalThread != null) {
            CommentBottomSheet(
                uiState = modalThread,
                layout = displayedUiState.layout,
                actions = commentSheetActions,
                isLikeEnabled = isCommentLikeEnabled,
                onGoToText = actions.onMoveToComment,
                waitingAiQuestionIds = waitingAiQuestionIds,
                aiQuestionRetry = aiQuestionRetry,
            )
        }

        if (commentSheet?.deletingCommentId != null) {
            DeleteCommentDialog(
                onDismissRequest = commentSheetActions.onDeleteCancel,
                onConfirm = commentSheetActions.onDeleteConfirm,
                errorMessage = commentSheet.deleteErrorMessage,
            )
        }
    }
}

@Composable
private fun rememberVisibleCommentedSentences(
    readerListState: ReaderListState,
    uiState: ReaderUiState,
): List<SentenceUiModel> {
    val currentUiState by rememberUpdatedState(uiState)
    var lastVisibleSentences by remember(readerListState) { mutableStateOf(emptyList<SentenceUiModel>()) }
    val visibleSentences by remember(readerListState) {
        derivedStateOf {
            val state = currentUiState
            if (!readerListState.hasPositionedInitialPassage ||
                readerListState.layoutRestoreRequest != null ||
                state.mode is ReaderMode.MovingTo
            ) {
                null
            } else {
                readerListState.visibleCommentedSentences(state.passages, state.layout)
            }
        }
    }
    val currentSentences = visibleSentences ?: return lastVisibleSentences
    SideEffect { lastVisibleSentences = currentSentences }
    return currentSentences
}

private fun CommentSheetUiState?.canOpenSentence(sentenceId: Long): Boolean {
    if (this == null) return true
    return this.sentenceId != sentenceId && canSwitchSentence
}

private fun panelSentences(
    visible: List<SentenceUiModel>,
    thread: CommentSheetUiState?,
    passages: LoadedPassages,
): List<SentenceUiModel> {
    if (thread == null || visible.any { it.sentenceId == thread.sentenceId }) return visible
    val ids = visible.mapTo(mutableSetOf(thread.sentenceId)) { it.sentenceId }
    val ordered = passages.items.flatMap { passage -> passage.sentences.filter { it.sentenceId in ids } }
    return if (ordered.none { it.sentenceId == thread.sentenceId }) {
        listOf(SentenceUiModel(thread.sentenceId, 0, thread.sentenceContent, thread.comments.size)) + visible
    } else {
        ordered
    }
}

class ReaderActions(
    val onBackClick: () -> Unit,
    val onSentenceClick: (SentenceUiModel) -> Unit,
    val onTableOfContentsClick: () -> Unit,
    val onTableOfContentsDismiss: () -> Unit,
    val onChapterClick: (ChapterUiModel) -> Unit,
    val onTextSettingClick: () -> Unit,
    val onTextSettingDismiss: () -> Unit,
    val onProgressChange: (Float) -> Unit,
    val onProgressChangeFinished: () -> Unit,
    val onLoadPrevious: () -> Unit,
    val onLoadNext: () -> Unit,
    val onVisiblePassageChange: (PassageUiModel) -> Unit,
    val onTargetPassageReached: (PassageUiModel) -> Unit,
    val onTargetPassageNotFound: (Int) -> Unit,
    val onCommentCollectionsClick: () -> Unit,
    val onCommentCollectionsDismiss: () -> Unit,
    val onCommentCollectionsRetry: () -> Unit,
    val onCommentCollectionFilterSelected: (CommentedSentenceFilter) -> Unit,
    val onCommentCardClick: (CommentedSentenceUiModel) -> Unit,
    val onCommentSentenceReveal: (CommentedSentenceUiModel, CommentSentenceRevealTrigger) -> Unit,
    val onMoveToComment: () -> Unit,
    val onReturnToPreviousReadingPosition: () -> Unit,
    val onInitialPositionApplied: (Int?) -> Unit = {},
    val onShowAllComments: () -> Unit = { onCommentCollectionFilterSelected(CommentedSentenceFilter.ALL) },
    val onSpoilerExposure: (CommentCollectionAction) -> Unit = {},
    val onReturnButtonShown: () -> Unit = {},
    val onVisibleCommentSentencesChange: (List<SentenceUiModel>) -> Unit = {},
    val onPanelThreadOpen: (SentenceUiModel) -> Unit = onSentenceClick,
    val onPanelThreadShown: (Long) -> Unit = {},
    val onPanelThreadRetry: (Long) -> Unit = {},
    val onPanelCommentAction: (SentenceUiModel, Long, ReaderPanelCommentAction) -> Unit = { _, _, _ -> },
    val onPanelLike: (Long, Long) -> Unit = { _, _ -> },
    val onPanelLikeErrorConsumed: () -> Unit = {},
    val onProgressSaveErrorDismiss: () -> Unit = {},
    val onPanelContentsShown: () -> Unit = {},
    val onPanelToggled: (CommentPanelAction) -> Unit = {},
    val onReaderSettingChange: (ReaderSetting, Int, (ReaderSettings) -> Unit) -> Unit = { _, _, _ -> },
    val onReaderThemeChange: (ReaderTheme) -> Unit = {},
    val onReaderFontChange: (ReaderFont, (ReaderSettings) -> Unit) -> Unit = { _, _ -> },
    val onReaderFontFallback: ((ReaderSettings) -> Unit) -> Unit = {},
    val onReaderSettingsReset: () -> Unit = {},
    val onReaderSettingFinished: () -> Unit = {},
    val onRetryReader: () -> Unit = {},
    val onRetryPassageLoad: () -> Unit = {},
    val onTelemetryTick: () -> Unit = {},
)

@Composable
private fun ReaderLoading(
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Composable
private fun ReaderLoadError(
    error: ApiErrorUi,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center,
    ) {
        ApiErrorContent(error, onRetry = onRetry, onBack = onBack)
    }
}

@Composable
private fun ReaderBar(
    visible: Boolean,
    isTopBar: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val direction = if (isTopBar) -1 else 1
    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth().pointerInput(Unit) {
            detectTapGestures(onTap = {})
        },
        enter = slideInVertically(animationSpec = tween(250)) { direction * it },
        exit = slideOutVertically(animationSpec = tween(250)) { direction * it },
    ) {
        content()
    }
}

@Composable
private fun ReaderContent(
    passages: List<PassageUiModel>,
    chapters: List<ChapterUiModel>,
    layout: ReaderLayout,
    readerListState: ReaderListState,
    contentPadding: PaddingValues,
    onBlankSpaceClick: (String, String) -> Unit,
    toggleBarsLabel: String,
    onSentenceClick: (SentenceUiModel) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnBlankSpaceClick by rememberUpdatedState(onBlankSpaceClick)
    val chaptersByStartPassage = remember(chapters) { chapters.associateBy { it.startPassageSequence } }
    fun chapterFor(passage: PassageUiModel): ChapterUiModel? = chaptersByStartPassage[passage.sequence]
        ?.takeIf { it.chapterId == passage.chapterId && it.title.isNotBlank() }
    LazyColumn(
        state = readerListState.listState,
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onTap = { offset ->
                    val margin = layout.horizontalMargin.dp.toPx()
                    val region = when {
                        offset.x < margin -> "left_margin"
                        offset.x > size.width - margin -> "right_margin"
                        else -> "body_blank"
                    }
                    currentOnBlankSpaceClick("blank_tap", region)
                })
            }
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction(toggleBarsLabel) {
                        onBlankSpaceClick("accessibility", "unknown")
                        true
                    },
                )
            },
        contentPadding = contentPadding,
    ) {
        itemsIndexed(
            items = passages,
            key = { _, passage -> passage.passageId },
        ) { index, passage ->
            DisposableEffect(readerListState, passage.passageId) {
                onDispose { readerListState.removeTextLayout(passage.passageId) }
            }
            val chapter = chapterFor(passage)
            val nextChapter = passages.getOrNull(index + 1)?.let { chapterFor(it) }
            val bottomSpacing = if (index < passages.lastIndex && nextChapter == null) {
                layout.paragraphSpacing.dp
            } else {
                0.dp
            }
            Column(modifier = Modifier.padding(bottom = bottomSpacing)) {
                if (chapter != null) {
                    ReaderChapterTitle(
                        title = chapter.title,
                        layout = layout,
                    )
                }
                PassageItem(
                    passage = passage,
                    layout = layout,
                    onSentenceClick = onSentenceClick,
                    onTextLayout = { text, result, textTop ->
                        readerListState.updateTextLayout(passage.passageId, layout, text, result, textTop)
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true, name = "전자책 리더 화면")
@Composable
private fun ReaderScreenPreview() {
    YeobaekTheme {
        ReaderScreen(
            isCommentLikeEnabled = true,
            uiState = ReaderUiState(
                loadState = ReaderLoadState.Success,
                title = "데미안",
                author = "헤르만 헤세",
                passages = LoadedPassages(
                    items = listOf(
                        PassageUiModel(
                            passageId = 1,
                            sequence = 1,
                            chapterId = 1,
                            sentences = listOf(
                                SentenceUiModel(
                                    sentenceId = 101,
                                    sequence = 1,
                                    content =
                                        "종이를 만지작거리다 아무 생각 없이 폈는데 그 안에 몇 마디 " +
                                            "말이 적혀 있는 것을 보았다.",
                                    commentCount = 0,
                                ),
                                SentenceUiModel(
                                    sentenceId = 102,
                                    sequence = 2,
                                    content =
                                        "그 위로 시선을 한 번 던지고는 말 한마디에 사로잡혀 버렸다.",
                                    commentCount = 1,
                                ),
                            ),
                        ),
                        PassageUiModel(
                            passageId = 2,
                            sequence = 2,
                            chapterId = 1,
                            sentences = listOf(
                                SentenceUiModel(201, 1, "\"새는 알에서 나오려고 투쟁한다.", 2),
                                SentenceUiModel(202, 2, "알은 세계이다.", 0),
                                SentenceUiModel(
                                    203,
                                    3,
                                    "태어나려는 자는 하나의 세계를 깨뜨려야 한다.\"",
                                    0,
                                ),
                            ),
                        ),
                        PassageUiModel(
                            passageId = 3,
                            sequence = 3,
                            chapterId = 1,
                            sentences = listOf(
                                SentenceUiModel(
                                    301,
                                    1,
                                    "이 글줄을 몇 차례 읽은 뒤 나는 깊은 생각에 빠졌다.",
                                    1,
                                ),
                                SentenceUiModel(302, 2, "어떤 의심도 불가능했다.", 0),
                            ),
                        ),
                        PassageUiModel(
                            passageId = 4,
                            sequence = 4,
                            chapterId = 1,
                            sentences = listOf(
                                SentenceUiModel(401, 1, "내 그림을 그가 받은 것이다.", 0),
                                SentenceUiModel(
                                    402,
                                    2,
                                    "그는 이해하였고 내가 해석하는 것을 도운 것이다.",
                                    0,
                                ),
                            ),
                        ),
                        PassageUiModel(
                            passageId = 5,
                            sequence = 5,
                            chapterId = 1,
                            sentences = listOf(
                                SentenceUiModel(
                                    501,
                                    1,
                                    "수업을 조금도 듣지 못한 채 그 시간이 갔다.",
                                    3,
                                ),
                                SentenceUiModel(502, 2, "다음 시간이 시작되었다.", 0),
                            ),
                        ),
                    ),
                ),
                readingSequence = 4,
                totalPassageCount = 5,
            ),
            commentSheet = null,
            actions = ReaderActions(
                onBackClick = {},
                onSentenceClick = {},
                onTableOfContentsClick = {},
                onTableOfContentsDismiss = {},
                onChapterClick = {},
                onTextSettingClick = {},
                onTextSettingDismiss = {},
                onProgressChange = {},
                onProgressChangeFinished = {},
                onLoadPrevious = {},
                onLoadNext = {},
                onVisiblePassageChange = {},
                onTargetPassageReached = {},
                onTargetPassageNotFound = {},
                onCommentCollectionsClick = {},
                onCommentCollectionsDismiss = {},
                onCommentCollectionsRetry = {},
                onCommentCollectionFilterSelected = {},
                onCommentCardClick = {},
                onCommentSentenceReveal = { _, _ -> },
                onMoveToComment = {},
                onReturnToPreviousReadingPosition = {},
            ),
            commentSheetActions = CommentSheetActions(
                onDismiss = {},
                onRetry = {},
                onInputChange = {},
                onSubmit = {},
                onEdit = {},
                onEditCancel = {},
                onDelete = {},
                onDeleteCancel = {},
                onDeleteConfirm = {},
                onReport = {},
                onReportResultConsumed = {},
                onScrollToLatestConsumed = {},
                onLike = {},
                onLikeErrorConsumed = {},
            ),
        )
    }
}
