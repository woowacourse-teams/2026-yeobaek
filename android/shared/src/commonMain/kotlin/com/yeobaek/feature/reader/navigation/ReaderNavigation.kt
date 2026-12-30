package com.yeobaek.feature.reader.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.yeobaek.core.analytics.CommentCollectionFilterTrigger
import com.yeobaek.core.app.AppContainer
import com.yeobaek.core.common.TrackScreen
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.feature.reader.CommentSheetActions
import com.yeobaek.feature.reader.ReaderActions
import com.yeobaek.feature.reader.ReaderCommentTarget
import com.yeobaek.feature.reader.ReaderProgressPersistence
import com.yeobaek.feature.reader.ReaderScreen
import com.yeobaek.feature.reader.ReaderTarget
import com.yeobaek.feature.reader.ReaderViewModel
import com.yeobaek.feature.reader.rememberReaderConfigurationChangeCheck
import kotlinx.serialization.Serializable

@Serializable
data class Reader(
    val groupId: Long,
    val passageSequence: Int? = null,
    val sentenceId: Long? = null,
    val notificationOpenId: String? = null,
)

@Serializable
data class PublicRoomReader(
    val publicRoomId: Long,
    val passageSequence: Int? = null,
    val sentenceId: Long? = null,
    val notificationOpenId: String? = null,
)

fun NavController.navigateToReader(
    groupId: Long,
    navOptions: NavOptions? = null,
) {
    navigate(
        route = Reader(
            groupId = groupId,
        ),
        navOptions = navOptions,
    )
}

fun NavController.navigateToPublicRoomReader(
    publicRoomId: Long,
    navOptions: NavOptions? = null,
) {
    navigate(
        route = PublicRoomReader(
            publicRoomId = publicRoomId,
        ),
        navOptions = navOptions,
    )
}

fun NavGraphBuilder.readerNavGraph(
    appContainer: AppContainer,
    navigateToBack: (entryId: String) -> Unit,
) {
    composable<Reader> { backStackEntry ->
        val route = backStackEntry.toRoute<Reader>()
        ReaderRoute(
            readerTarget = ReaderTarget.Group(route.groupId),
            notificationOpenId = route.notificationOpenId,
            commentTarget = ReaderCommentTarget.from(route.passageSequence, route.sentenceId),
            trackedScreen = TrackedScreen.READER,
            appContainer = appContainer,
            onBackClick = { navigateToBack(backStackEntry.id) },
        )
    }
}

fun NavGraphBuilder.publicRoomReaderNavGraph(
    appContainer: AppContainer,
    navigateToBack: (entryId: String) -> Unit,
) {
    composable<PublicRoomReader> { backStackEntry ->
        val route = backStackEntry.toRoute<PublicRoomReader>()
        ReaderRoute(
            readerTarget = ReaderTarget.PublicRoom(route.publicRoomId),
            notificationOpenId = route.notificationOpenId,
            commentTarget = ReaderCommentTarget.from(route.passageSequence, route.sentenceId),
            trackedScreen = TrackedScreen.PUBLIC_ROOM_READER,
            appContainer = appContainer,
            onBackClick = { navigateToBack(backStackEntry.id) },
        )
    }
}

@Composable
private fun ReaderRoute(
    readerTarget: ReaderTarget,
    notificationOpenId: String?,
    commentTarget: ReaderCommentTarget?,
    trackedScreen: TrackedScreen,
    appContainer: AppContainer,
    onBackClick: () -> Unit,
) {
    val readerViewModel = viewModel<ReaderViewModel>(
        factory = ReaderViewModel.readerViewModelFactory(
            readerTarget = readerTarget,
            notificationOpenId = notificationOpenId,
            commentTarget = commentTarget,
            bookRepository = appContainer.bookRepository,
            groupRepository = appContainer.groupRepository,
            publicRoomRepository = appContainer.publicRoomRepository,
            readerRepository = appContainer.readerRepository,
            readerPreferences = appContainer.readerPreferences,
            commentRepository = appContainer.commentRepository,
            aiQuestionRetryStore = (readerTarget as? ReaderTarget.Group)?.let { target ->
                appContainer.aiQuestionRetryStore(target.id)
            },
            crashReporter = appContainer.crashReporter,
            analyticsTracker = appContainer.analyticsTracker,
            notifications = appContainer.notifications,
            progressPersistence = ReaderProgressPersistence(
                memberId = appContainer.userPreferences.getUserId(),
                target = readerTarget,
                store = appContainer.readingProgressStore,
                sync = appContainer.readingProgressSync,
            ),
            isCommentLikeEnabled = {
                appContainer.appConfigRepository.state.value.featureFlags.commentLikeEnabled
            },
        ),
    )
    val appConfig by appContainer.appConfigRepository.state.collectAsStateWithLifecycle()
    TrackScreen(
        crashReporter = appContainer.crashReporter,
        analyticsTracker = appContainer.analyticsTracker,
        screen = if (readerViewModel.uiState.isCommentCollectionsVisible) {
            TrackedScreen.COMMENT_COLLECTION
        } else {
            trackedScreen
        },
    )
    val isChangingConfiguration = rememberReaderConfigurationChangeCheck()
    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        readerViewModel.onScreenStarted()
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (!isChangingConfiguration()) readerViewModel.onScreenStopped()
    }
    val commentSheet = readerViewModel.commentSheet
    val actions = remember(readerViewModel, onBackClick) {
        ReaderActions(
            onRetryReader = readerViewModel::retryReader,
            onRetryPassageLoad = readerViewModel::retryPassageLoad,
            onBackClick = { readerViewModel.exitReader(onBackClick) },
            onSentenceClick = readerViewModel::openSentenceComments,
            onTableOfContentsClick = readerViewModel::openTableOfContents,
            onTableOfContentsDismiss = readerViewModel::dismissTableOfContents,
            onChapterClick = readerViewModel::selectChapter,
            onTextSettingClick = readerViewModel::toggleTextSettingMenu,
            onTextSettingDismiss = readerViewModel::dismissTextSettingMenu,
            onReaderSettingChange = readerViewModel::updateReaderSetting,
            onReaderThemeChange = readerViewModel::selectReaderTheme,
            onReaderFontChange = readerViewModel::selectReaderFont,
            onReaderFontFallback = readerViewModel::fallbackReaderFont,
            onReaderSettingsReset = readerViewModel::resetReaderSettings,
            onReaderSettingFinished = readerViewModel::persistReaderSettings,
            onTelemetryTick = readerViewModel::tickTelemetry,
            onProgressChange = readerViewModel::selectProgress,
            onProgressChangeFinished = readerViewModel::moveToSelectedProgress,
            onLoadPrevious = readerViewModel::loadPreviousPassages,
            onLoadNext = readerViewModel::loadNextPassages,
            onVisiblePassageChange = readerViewModel::updateReadingPassage,
            onTargetPassageReached = readerViewModel::completeMoveToPassage,
            onTargetPassageNotFound = readerViewModel::cancelMoveToPassage,
            onCommentCollectionsClick = readerViewModel::openCommentCollections,
            onCommentCollectionsDismiss = readerViewModel::dismissCommentCollections,
            onCommentCollectionsRetry = readerViewModel::getCommentCollections,
            onCommentCollectionFilterSelected = { readerViewModel.selectCommentCollectionFilter(it) },
            onShowAllComments = {
                readerViewModel.selectCommentCollectionFilter(
                    CommentedSentenceFilter.ALL,
                    CommentCollectionFilterTrigger.EMPTY_STATE_CTA,
                )
            },
            onCommentCardClick = readerViewModel::openSentenceCommentsByCollection,
            onCommentSentenceReveal = readerViewModel::onCommentSentenceRevealed,
            onSpoilerExposure = readerViewModel::onSpoilerExposure,
            onReturnButtonShown = readerViewModel::onReturnButtonShown,
            onMoveToComment = readerViewModel::moveToSelectedComment,
            onReturnToPreviousReadingPosition = readerViewModel::returnToReadingAnchor,
            onInitialPositionApplied = readerViewModel::onInitialPositionApplied,
            onVisibleCommentSentencesChange = readerViewModel.panelComments::updateVisible,
            onPanelThreadOpen = readerViewModel::openPanelThread,
            onPanelThreadShown = readerViewModel::onPanelThreadShown,
            onPanelThreadRetry = readerViewModel.panelComments::refresh,
            onPanelCommentAction = readerViewModel::handlePanelCommentAction,
            onPanelLike = readerViewModel::togglePanelCommentLike,
            onPanelLikeErrorConsumed = readerViewModel::consumePanelLikeError,
            onProgressSaveErrorDismiss = readerViewModel::dismissProgressSaveError,
            onPanelContentsShown = readerViewModel.commentAnalytics::panelContentsShown,
            onPanelToggled = readerViewModel::onCommentPanelToggled,
        )
    }
    val commentSheetActions = remember(commentSheet) {
        CommentSheetActions(
            onDismiss = readerViewModel::dismissCommentSheet,
            onRetry = commentSheet::retryLoad,
            onInputChange = commentSheet::updateInput,
            onSubmit = commentSheet::submit,
            onEdit = commentSheet::startEditing,
            onEditCancel = commentSheet::cancelEditing,
            onDelete = commentSheet::requestDelete,
            onDeleteCancel = commentSheet::cancelDelete,
            onDeleteConfirm = commentSheet::confirmDelete,
            onReport = commentSheet::report,
            onReportResultConsumed = commentSheet::consumeReportResult,
            onScrollToLatestConsumed = commentSheet::consumeScrollToLatest,
            onLike = commentSheet::toggleLike,
            onLikeErrorConsumed = commentSheet::consumeLikeError,
            onContentsShown = readerViewModel::onCommentSheetContentsShown,
            onComposeStarted = commentSheet::startComposing,
            onAiQuestionTargetSelected = commentSheet::selectAiQuestionTarget,
            onRetryAiQuestion = commentSheet::retryAiQuestion,
            onAiCommentShown = readerViewModel.commentAnalytics::aiCommentShown,
        )
    }

    ReaderScreen(
        uiState = readerViewModel.uiState,
        commentSheet = commentSheet.uiState,
        actions = actions,
        commentSheetActions = commentSheetActions,
        isCommentLikeEnabled = appConfig.featureFlags.commentLikeEnabled,
        panelThreads = readerViewModel.panelComments.threads,
        panelLikeError = readerViewModel.panelLikeError,
        progressSaveError = readerViewModel.progressSaveError,
        readingSessionId = readerViewModel.commentAnalytics.activeReadingSessionId,
        telemetry = readerViewModel.readerTelemetry,
        settingsDialogState = readerViewModel.settingsDialogState,
        waitingAiQuestionIds = commentSheet.waitingAiQuestionIds,
        aiQuestionRetry = commentSheet.aiQuestionRetryUiState,
    )
}
