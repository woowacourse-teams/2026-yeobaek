package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.ChapterSelected
import com.yeobaek.core.analytics.CommentCollectionAction
import com.yeobaek.core.analytics.CommentCollectionCardContext
import com.yeobaek.core.analytics.CommentCollectionEnd
import com.yeobaek.core.analytics.CommentCollectionFilterSelected
import com.yeobaek.core.analytics.CommentCollectionFilterTrigger
import com.yeobaek.core.analytics.CommentCollectionLoadCounts
import com.yeobaek.core.analytics.CommentCollectionLoadTrigger
import com.yeobaek.core.analytics.CommentCollectionLoaded
import com.yeobaek.core.analytics.CommentPanelAction
import com.yeobaek.core.analytics.CommentPassageJumped
import com.yeobaek.core.analytics.CommentSentenceRevealTrigger
import com.yeobaek.core.analytics.CommentSheetSource
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.analytics.FontSizeChanged
import com.yeobaek.core.analytics.ProgressSeeked
import com.yeobaek.core.analytics.ReaderClosed
import com.yeobaek.core.analytics.ReaderPositionCleared
import com.yeobaek.core.analytics.ReaderPositionReturned
import com.yeobaek.core.analytics.ReaderProgressRestored
import com.yeobaek.core.analytics.ReaderResumeSource
import com.yeobaek.core.analytics.ReaderReturnAction
import com.yeobaek.core.analytics.ReaderReturnEvent
import com.yeobaek.core.analytics.ReaderSessionEnd
import com.yeobaek.core.analytics.ReaderSettingsChangeTrigger
import com.yeobaek.core.analytics.ReadingPositionClearedBy
import com.yeobaek.core.analytics.ReadingReturnAnchor
import com.yeobaek.core.analytics.TableOfContentsClosed
import com.yeobaek.core.analytics.TableOfContentsOpened
import com.yeobaek.core.analytics.TextSettingClosed
import com.yeobaek.core.analytics.TextSettingOpened
import com.yeobaek.core.analytics.analyticsProperties
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.core.notification.AppNotifications
import com.yeobaek.core.notification.CommentNotification
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderFontSelectionOrigin
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.core.readersettings.layout
import com.yeobaek.core.readingprogress.ReadingProgress
import com.yeobaek.core.readingprogress.ReadingProgressSyncReason
import com.yeobaek.data.local.AiQuestionRetryStore
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.data.model.CommentLikeModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.data.model.MyProgressModel
import com.yeobaek.data.model.PassageModel
import com.yeobaek.data.model.PassagesModel
import com.yeobaek.data.model.toUiModel
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.data.repository.PublicRoomRepository
import com.yeobaek.data.repository.ReaderRepository
import com.yeobaek.feature.reader.component.ReaderSettingsDialogState
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.CommentUiModel
import com.yeobaek.feature.reader.model.CommentedSentenceUiModel
import com.yeobaek.feature.reader.model.CommentedSentencesUiModel
import com.yeobaek.feature.reader.model.LoadedPassages
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.feature.reader.model.toUiModel
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

class ReaderViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val readerTarget: ReaderTarget,
    private val bookRepository: BookRepository,
    private val groupRepository: GroupRepository,
    private val publicRoomRepository: PublicRoomRepository,
    private val readerRepository: ReaderRepository,
    private val readerPreferences: ReaderPreferences,
    private val commentRepository: CommentRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
    private val notifications: AppNotifications,
    private val isCommentLikeEnabled: () -> Boolean,
    private val progressPersistence: ReaderProgressPersistence,
    private val commentTarget: ReaderCommentTarget? = null,
    private val notificationOpenId: String? = null,
    aiQuestionRetryStore: AiQuestionRetryStore? = null,
) : ViewModel() {
    var uiState by mutableStateOf(
        ReaderUiState(
            readerSettings = readerPreferences.getSettings(),
        ),
    )
        private set

    var settingsDialogState = ReaderSettingsDialogState(viewModelScope)
        private set

    private val viewerSettings = ReaderSettingsEditor(
        preferences = readerPreferences,
        current = { uiState.readerSettings },
        onChange = { uiState = uiState.copy(readerSettings = it) },
    )

    private val readingSpace = when (readerTarget) {
        is ReaderTarget.Group -> "group"
        is ReaderTarget.PublicRoom -> "public_room"
    }
    private val publicRoomId = (readerTarget as? ReaderTarget.PublicRoom)?.id
    private val readingProperties: Map<String, Any> = buildMap {
        put("reading_space", readingSpace)
        (readerTarget as? ReaderTarget.Group)?.let { put("group_id", it.id) }
        publicRoomId?.let { put("public_room_id", it) }
        notificationOpenId?.let { put("notification_open_id", it) }
    }
    private val trackReaderEvent: (AnalyticsEvent) -> Unit = { event ->
        val extras =
            readingProperties +
                uiState.readerSettings.analyticsProperties(readerPreferences::fontAnalyticsId) +
                readerTelemetry.context() +
                buildMap {
                    put("event_id", Uuid.random().toString())
                    currentBookId?.let { put("book_id", it) }
                    if (event is ReaderClosed) putAll(readerTelemetry.summary())
                    if (event.name in setOf("comment_sheet_contents_shown", "comment_panel_contents_shown")) {
                        putAll(readerTelemetry.fontProperties(readerTelemetry.displayedFont, "quote"))
                        put("quote_font_size", 15)
                        put("quote_line_height", 24)
                        put("quote_font_weight", "regular")
                    }
                }
        analyticsTracker.track(event, extras.filterKeys { it !in event.properties })
    }
    val readerTelemetry = ReaderTelemetry(
        current = { uiState.readerSettings },
        emit = { trackReaderEvent(it) },
        customFontId = readerPreferences::fontAnalyticsId,
        fontOrigin = readerPreferences::getFontSelectionOrigin,
    )
    private var committedSettings = uiState.readerSettings
    private val readingSession = ReadingSessionTracker(trackEvent = trackReaderEvent)
    private val settingsTracker =
        ReaderSettingsTracker(uiState.readerSettings, trackReaderEvent, readerPreferences::fontAnalyticsId)
    private val commentCollectionSession = CommentCollectionSessionTracker(trackEvent = trackReaderEvent)

    // 글자 설정 메뉴를 열었을 때의 크기. 메뉴가 닫힐 때 최종 크기와 비교해 한 번만 기록한다.
    private var fontSizeAtMenuOpen: Int? = null
    private var textSettingsInitialFontSize: Int? = null
    private var isScreenStarted = false
    private var hasScreenStarted = false

    private val commentSpace = when (readerTarget) {
        is ReaderTarget.Group -> CommentSpace.Group(groupId = readerTarget.id)
        is ReaderTarget.PublicRoom -> CommentSpace.PublicRoom(publicRoomId = readerTarget.id)
    }

    val panelComments = ReaderPanelComments(
        scope = viewModelScope,
        onCommentsViewed = ::markCommentsViewed,
    ) { sentenceId ->
        loadPanelComments(sentenceId)
    }

    var panelLikeError by mutableStateOf<String?>(null)
        private set

    val commentAnalytics = CommentSheetAnalytics(
        trackEvent = trackReaderEvent,
        readingSession = readingSession,
        bookId = { currentBookId },
        passageSequenceOf = { sentenceId -> uiState.passages.findPassageSequenceBySentenceId(sentenceId) },
        isAfterJump = { uiState.returnPassageSequence != null },
        isCommentLikeEnabled = isCommentLikeEnabled,
        clubId = (commentSpace as? CommentSpace.Group)?.groupId,
    )

    val commentSheet = CommentSheetController(
        savedStateHandle = savedStateHandle,
        commentSpace = commentSpace,
        commentRepository = commentRepository,
        crashReporter = crashReporter,
        scope = viewModelScope,
        crashContext = { operation, sentenceId, itemCount ->
            readerContext(
                operation = operation,
                passageSequence = uiState.passages.findPassageSequenceBySentenceId(sentenceId),
                itemCount = itemCount,
            )
        },
        onCommentCountChanged = onCommentCountChanged@{ sentenceId, commentCount ->
            val updatedPassages = uiState.passages.updateCommentCount(
                sentenceId = sentenceId,
                commentCount = commentCount,
            )
            if (isNewCommentSheetOpen()) {
                uiState = uiState.copy(passages = updatedPassages)
                return@onCommentCountChanged
            }

            val shouldReloadCommentCollections = uiState.isCommentCollectionsVisible &&
                commentCount > 0 &&
                uiState.commentedSentences.sentences.none { sentence ->
                    sentence.sentenceId == sentenceId
                }
            val updatedCommentedSentences = uiState.commentedSentences.updateCommentCount(
                sentenceId = sentenceId,
                commentCount = commentCount,
            )
            uiState = uiState.copy(
                passages = updatedPassages,
                commentedSentences = updatedCommentedSentences,
                commentedSentenceMode = if (
                    uiState.isCommentCollectionsVisible &&
                    uiState.commentedSentenceMode == CommentedSentenceMode.Exists &&
                    updatedCommentedSentences.sentences.isEmpty()
                ) {
                    CommentedSentenceMode.None
                } else {
                    uiState.commentedSentenceMode
                },
            )
            if (shouldReloadCommentCollections) {
                loadCommentCollections(CommentCollectionLoadTrigger.COMMENT_CHANGED, isRefreshing = false)
            }
        },
        analytics = commentAnalytics,
        onCommentsViewed = ::handleCommentsViewed,
        onCommentsUpdated = panelComments::replace,
        onLikeUpdated = panelComments::updateLike,
        isCommentLikeEnabled = isCommentLikeEnabled,
        isPanelLikePending = panelComments::isLikePending,
        aiQuestionRetryStore = aiQuestionRetryStore,
        panelCommentsFor = { sentenceId -> (panelComments.threads[sentenceId] as? ReaderPanelThread.Loaded)?.comments },
        onAiReplyOutsideSheet = panelComments::applyAiReplyResult,
    )

    private suspend fun loadPanelComments(sentenceId: Long): List<CommentUiModel> {
        val comments = commentRepository.getComments(commentSpace, sentenceId).comments.map { it.toUiModel() }
        return commentSheet.visibleCommentsAfterAiRetry(sentenceId, comments)
    }

    private var readerLoadJob: Job? = null
    private var pagingJob: Job? = null
    private var moveToPassageJob: Job? = null
    private var isSavingForBack = false
    private var commentCollectionsJob: Job? = null
    private var newCommentCountJob: Job? = null
    private var groupCommentSummaryJob: Job? = null
    private var commentNotificationJob: Job? = null
    private var viewedNewCommentSentenceId: Long? = null
    private var collectionLoadFailure: String? = null
    private var returnAnchor: ReadingReturnAnchor? = null
    private var shownReturnAnchorId: String? = null
    private var returningToAnchor = false

    private var currentBookId: Long? = null
    private var positionHasChanged = false
    private var latestPositionCheckpoint: Deferred<ReadingProgress>? = null
    private var restoredLocalProgress: ReadingProgress? = null
    var progressSaveError by mutableStateOf<String?>(null)
        private set
    private var resumeSource = ReaderResumeSource.UNKNOWN
    private var expectedResumeSequence: Int? = null
    private var initialPositionRecorded = false

    init {
        loadReader()
    }

    fun retryReader() {
        if (uiState.loadState is ReaderLoadState.Failed) loadReader()
    }

    private fun loadReader() {
        if (readerLoadJob?.isActive == true) return
        uiState = uiState.copy(loadState = ReaderLoadState.Loading)
        track(CrashOperation.READER_LOAD_STARTED, CrashLogLevel.DEBUG)
        readerLoadJob = viewModelScope.launch {
            val initialCommentTarget = commentTarget.takeUnless {
                savedStateHandle.get<Boolean>(NOTIFICATION_OPENED_KEY) == true
            }
            resumeSource = if (initialCommentTarget == null) {
                ReaderResumeSource.UNKNOWN
            } else {
                ReaderResumeSource.NOTIFICATION
            }
            expectedResumeSequence = initialCommentTarget?.passageSequence

            try {
                val localSnapshotCaptured = try {
                    progressPersistence.captureProgressAtEntry()
                    true
                } catch (exception: CancellationException) {
                    throw exception
                } catch (exception: Exception) {
                    recordFailure(exception, CrashOperation.READER_PROGRESS_RESTORE_FAILED)
                    false
                }
                readerTelemetry.rendering.phase = "reader_detail"
                val readerDetail = getReaderDetail()
                currentBookId = readerDetail.bookId
                readerTelemetry.rendering.phase = "progress_restore"
                restoredLocalProgress = if (localSnapshotCaptured) {
                    try {
                        progressPersistence.resumeProgress(readerDetail.bookId, readerDetail.passageCount)
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (exception: Exception) {
                        recordFailure(exception, CrashOperation.READER_PROGRESS_RESTORE_FAILED)
                        null
                    }
                } else {
                    null
                }
                if (initialCommentTarget == null) {
                    expectedResumeSequence = restoredLocalProgress?.passageSequence
                        ?: readerDetail.myProgress?.lastReadPassageSequence
                    resumeSource = when {
                        restoredLocalProgress != null -> ReaderResumeSource.LOCAL_PENDING
                        expectedResumeSequence == null -> ReaderResumeSource.BOOK_START
                        else -> ReaderResumeSource.SAVED_PROGRESS
                    }
                }

                readerTelemetry.rendering.phase = "chapters"
                val passageCount = readerDetail.passageCount
                val chapters = when (readerTarget) {
                    is ReaderTarget.Group -> bookRepository.getBookDetail(
                        bookId = readerDetail.bookId,
                    ).chapters.map { chapter -> chapter.toUiModel() }

                    is ReaderTarget.PublicRoom -> listOf(
                        ChapterUiModel(
                            chapterId = readerDetail.bookId,
                            endPassageSequence = passageCount,
                            sequence = 1,
                            startPassageSequence = FIRST_PASSAGE_SEQUENCE,
                            title = readerDetail.title,
                        ),
                    )
                }

                val initialReadingSequence = when (readerTarget) {
                    is ReaderTarget.Group -> 0
                    is ReaderTarget.PublicRoom -> FIRST_PASSAGE_SEQUENCE.takeIf { passageCount > 0 } ?: 0
                }
                if (initialCommentTarget != null) {
                    require(initialCommentTarget.passageSequence in FIRST_PASSAGE_SEQUENCE..passageCount)
                }
                val readingSequence = (
                    initialCommentTarget?.passageSequence ?: restoredLocalProgress?.passageSequence
                        ?: readerDetail.myProgress?.lastReadPassageSequence
                        ?: initialReadingSequence
                    )
                    .coerceIn(
                        minimumValue = 0,
                        maximumValue = passageCount,
                    )

                readerTelemetry.rendering.phase = "passages"
                val passageModels = if (passageCount == 0) {
                    emptyList()
                } else {
                    val passageRange = passageRangeForTarget(
                        targetSequence = readingSequence,
                        totalPassageCount = passageCount,
                    )
                    getPassages(
                        from = passageRange.first,
                        to = passageRange.last,
                    ).passages
                }

                val loadedPassages = LoadedPassages(passageModels.map(PassageModel::toUiModel))
                val notificationSentence = initialCommentTarget?.let { target ->
                    requireNotNull(target.findSentence(loadedPassages.items))
                }
                uiState = uiState.copy(
                    title = readerDetail.title,
                    author = readerDetail.authors.joinToString(", "),
                    chapters = chapters,
                    passages = loadedPassages,
                    readingSequence = readingSequence,
                    totalPassageCount = passageCount,
                    loadState = ReaderLoadState.Success,
                )
                if (initialCommentTarget != null && notificationSentence != null) {
                    savedStateHandle[NOTIFICATION_OPENED_KEY] = true
                    commentSheet.open(
                        sentence = notificationSentence,
                        passageSequence = initialCommentTarget.passageSequence,
                        scrollToLatest = true,
                        source = CommentSheetSource.NOTIFICATION,
                    )
                } else {
                    restoreCommentSheetIfNeeded()
                }
                track(
                    operation = CrashOperation.READER_LOADED,
                    passageSequence = readingSequence.takeIf { it > 0 },
                    itemCount = passageModels.size,
                )
                readerTelemetry.rendering.phase = "font_or_layout"
                refreshNewCommentStatus()
                startReadingSessionIfReady()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                trackInitialPosition(EventResult.FAILURE, initialSequence = null)
                recordFailure(exception, CrashOperation.READER_LOAD_FAILED)
                readerTelemetry.rendering.failed("data_load_failed")
                val error = if (initialCommentTarget != null && exception is IllegalArgumentException) {
                    ApiErrorUi("알림의 본문 또는 문장을 열 수 없어요. 대상이 삭제되었을 수 있어요.", ApiRecovery.GO_BACK)
                } else {
                    exception.apiError("본문을 불러오지 못했어요. 다시 시도해 주세요.")
                }
                uiState = uiState.copy(loadState = ReaderLoadState.Failed(error))
            }
        }
    }

    private suspend fun restoreCommentSheetIfNeeded() {
        val sentenceId = commentSheet.pendingRestoreSentenceId ?: return
        val sentence = try {
            uiState.passages.findSentence(sentenceId) ?: run {
                val sequence = commentSheet.pendingRestorePassageSequence ?: return
                if (sequence !in FIRST_PASSAGE_SEQUENCE..uiState.totalPassageCount) return
                LoadedPassages(getPassages(from = sequence, to = sequence).passages.map(PassageModel::toUiModel))
                    .findSentence(sentenceId)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            recordFailure(
                exception = exception,
                operation = CrashOperation.COMMENT_SHEET_LOAD_FAILED,
                passageSequence = commentSheet.pendingRestorePassageSequence,
            )
            return
        } ?: return

        commentSheet.restore(sentence)
    }

    fun loadPreviousPassages() {
        val firstSequence = uiState.passages.firstSequence ?: return

        if (
            uiState.passageError != null ||
            uiState.isLoadingMorePassages ||
            uiState.mode != ReaderMode.Idle
        ) {
            return
        }

        val window = previousPassageRange(firstSequence) ?: return

        uiState = uiState.copy(isLoadingMorePassages = true)

        track(CrashOperation.READER_PREVIOUS_PAGE_LOAD, CrashLogLevel.DEBUG, passageSequence = window.first)

        pagingJob = viewModelScope.launch {
            try {
                val previousPassages = getPassages(
                    from = window.first,
                    to = window.last,
                ).passages.map(PassageModel::toUiModel)

                uiState = uiState.copy(
                    passages = uiState.passages.addPrevious(previousPassages),
                    isLoadingMorePassages = false,
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(exception, CrashOperation.READER_PREVIOUS_PAGE_FAILED, passageSequence = window.first)
                uiState = uiState.copy(
                    isLoadingMorePassages = false,
                    passageError = PassageLoadError(
                        PassageLoadRequest.Previous,
                        exception.apiError("이전 문단을 불러오지 못했어요."),
                    ),
                )
            }
        }
    }

    fun loadNextPassages() {
        val lastSequence = uiState.passages.lastSequence ?: return

        if (
            uiState.passageError != null ||
            uiState.isLoadingMorePassages ||
            uiState.mode != ReaderMode.Idle
        ) {
            return
        }

        val window = nextPassageRange(
            lastLoadedSequence = lastSequence,
            totalPassageCount = uiState.totalPassageCount,
        ) ?: return

        uiState = uiState.copy(isLoadingMorePassages = true)
        track(CrashOperation.READER_NEXT_PAGE_LOAD, CrashLogLevel.DEBUG, passageSequence = window.first)
        pagingJob = viewModelScope.launch {
            try {
                val nextPassages = getPassages(
                    from = window.first,
                    to = window.last,
                ).passages.map(PassageModel::toUiModel)

                uiState = uiState.copy(
                    passages = uiState.passages.addNext(nextPassages),
                    isLoadingMorePassages = false,
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(exception, CrashOperation.READER_NEXT_PAGE_FAILED, passageSequence = window.first)
                uiState = uiState.copy(
                    isLoadingMorePassages = false,
                    passageError = PassageLoadError(PassageLoadRequest.Next, exception.apiError("다음 문단을 불러오지 못했어요.")),
                )
            }
        }
    }

    fun retryPassageLoad() {
        val failure = uiState.passageError ?: return
        if (!failure.error.canRetry) return
        uiState = uiState.copy(passageError = null)
        when (val request = failure.request) {
            PassageLoadRequest.Previous -> loadPreviousPassages()
            PassageLoadRequest.Next -> loadNextPassages()
            is PassageLoadRequest.Seek -> moveToPassage(request.sequence, request.isReturn)
        }
    }

    fun updateReadingPassage(passage: PassageUiModel) {
        if (
            uiState.mode != ReaderMode.Idle ||
            passage.sequence !in FIRST_PASSAGE_SEQUENCE..uiState.totalPassageCount ||
            passage.sequence == uiState.readingSequence
        ) {
            return
        }

        uiState = uiState.copy(readingSequence = passage.sequence)
        positionHasChanged = true
        checkpointPosition(passage, ReadingProgressSyncReason.CHECKPOINT)
        readingSession.onPassageReached(passage.sequence)
        refreshGroupCommentSummaries(waitMillis = COMMENT_SUMMARY_SETTLE_MILLIS)
        crashReporter.updateContext(
            readerContext(CrashOperation.READER_POSITION_UPDATED, passageSequence = passage.sequence),
        )
    }

    fun onInitialPositionApplied(sequence: Int?) {
        if (initialPositionRecorded) return
        initialPositionRecorded = true
        if (sequence != null && sequence in 1..uiState.totalPassageCount) {
            uiState = uiState.copy(readingSequence = sequence)
        }
        val matchesSavedPosition = expectedResumeSequence == null ||
            (sequence != null && sequence == expectedResumeSequence)
        trackInitialPosition(
            result = if (matchesSavedPosition) EventResult.SUCCESS else EventResult.FAILURE,
            initialSequence = sequence,
        )
    }

    private fun trackInitialPosition(result: EventResult, initialSequence: Int?) {
        crashReporter.track(
            level = if (result == EventResult.SUCCESS) CrashLogLevel.INFO else CrashLogLevel.WARN,
            context = readerContext(CrashOperation.READER_PROGRESS_RESTORED, initialSequence).copy(
                progressRevision = restoredLocalProgress?.revision,
                resumeSource = resumeSource.value,
                expectedPassageSequence = expectedResumeSequence,
                initialPassageSequence = initialSequence,
            ),
        )
        trackReaderEvent(
            ReaderProgressRestored(
                bookId = currentBookId,
                readingSessionId = readingSession.sessionId,
                source = resumeSource,
                result = result,
                expectedPassageSequence = expectedResumeSequence,
                initialPassageSequence = initialSequence,
                progressRevision = restoredLocalProgress?.revision,
            ),
        )
    }

    fun saveReadingProgress(trigger: ReaderSessionEnd, onComplete: () -> Unit = {}) {
        if (trigger == ReaderSessionEnd.BACK && isSavingForBack) return
        val reason = when (trigger) {
            ReaderSessionEnd.BACK -> ReadingProgressSyncReason.BACK
            ReaderSessionEnd.BACKGROUND -> ReadingProgressSyncReason.BACKGROUND
        }
        val passage = uiState.passages.findBySequence(uiState.readingSequence)
        if (!positionHasChanged || passage == null || uiState.loadState != ReaderLoadState.Success) {
            progressPersistence.requestSync(reason)
            onComplete()
            return
        }
        val checkpointAtSave = latestPositionCheckpoint
        val receipt = currentBookId?.let { progressPersistence.checkpoint(it, passage, reason) }
        if (trigger == ReaderSessionEnd.BACK) isSavingForBack = true
        viewModelScope.launch {
            try {
                receipt?.await()
                if (trigger == ReaderSessionEnd.BACK && latestPositionCheckpoint !== checkpointAtSave) {
                    var newerCheckpoint: Deferred<ReadingProgress>?
                    do {
                        newerCheckpoint = latestPositionCheckpoint
                        newerCheckpoint?.await()
                    } while (newerCheckpoint !== latestPositionCheckpoint)
                    progressPersistence.requestSync(reason)
                }
                progressSaveError = null
                onComplete()
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                progressSaveError = "읽던 위치를 기기에 저장하지 못했어요. 다시 시도해 주세요."
            } finally {
                if (trigger == ReaderSessionEnd.BACK) isSavingForBack = false
            }
        }
    }

    fun dismissProgressSaveError() {
        progressSaveError = null
    }

    private fun checkpointPosition(passage: PassageUiModel, reason: ReadingProgressSyncReason) {
        val bookId = currentBookId ?: return
        val receipt = progressPersistence.checkpoint(bookId, passage, reason) ?: return
        latestPositionCheckpoint = receipt
        viewModelScope.launch {
            try {
                receipt.await()
                progressSaveError = null
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                progressSaveError = "읽던 위치를 기기에 저장하지 못했어요. 다시 시도해 주세요."
            }
        }
    }

    fun selectProgress(progress: Float) {
        readerTelemetry.navigation.superseded()
        if (uiState.mode !is ReaderMode.SelectingProgress) {
            moveToPassageJob?.cancel()
            cancelPaginationLoads()
        }
        trackReadingPositionCleared(ReadingPositionClearedBy.PROGRESS_BAR)

        uiState = uiState.copy(
            mode = ReaderMode.SelectingProgress(
                progress = progress.coerceIn(0f, 100f),
            ),
            returnPassageSequence = null,
        )
    }

    fun moveToSelectedProgress() {
        val selectingProgress = uiState.mode as? ReaderMode.SelectingProgress ?: return
        val targetSequence = progressToSequence(
            progress = selectingProgress.progress,
            totalPassageCount = uiState.totalPassageCount,
        )
        val bookId = currentBookId
        if (bookId != null && targetSequence != uiState.readingSequence) {
            trackReaderEvent(
                ProgressSeeked(
                    bookId = bookId,
                    fromProgress = uiState.readingProgress,
                    toProgress = selectingProgress.progress,
                ),
            )
        }
        moveToPassage(targetSequence)
    }

    fun openTableOfContents() {
        commitFontSizeChange(closeReason = "navigation")
        trackReaderEvent(
            TableOfContentsOpened(
                currentBookId,
                readerTelemetry.navigation.tocOpened(
                    chapterSequenceFor(uiState.readingSequence),
                    uiState.chapters.size,
                ),
            ),
        )
        uiState = uiState.copy(
            isTableOfContentsVisible = true,
            isTextSettingMenuExpanded = false,
        )
    }

    fun dismissTableOfContents() {
        if (!uiState.isTableOfContentsVisible) return
        trackReaderEvent(
            TableOfContentsClosed(
                currentBookId,
                chapterSelected = false,
                details = readerTelemetry.navigation.tocClosed("dismiss"),
            ),
        )
        uiState = uiState.copy(isTableOfContentsVisible = false)
    }

    fun selectChapter(chapter: ChapterUiModel) {
        val targetSequence = chapter.startPassageSequence
        trackReaderEvent(
            ChapterSelected(
                bookId = currentBookId,
                chapterSequence = chapter.sequence,
                details = readerTelemetry.navigation.selected(chapter, chapterSequenceFor(uiState.readingSequence)),
            ),
        )
        track(
            operation = CrashOperation.READER_CHAPTER_SELECTED,
            passageSequence = targetSequence,
            chapterSequence = chapter.sequence,
        )
        trackReadingPositionCleared(ReadingPositionClearedBy.TABLE_OF_CONTENTS)
        if (uiState.isTableOfContentsVisible) {
            trackReaderEvent(
                TableOfContentsClosed(
                    currentBookId,
                    chapterSelected = true,
                    details = readerTelemetry.navigation.tocClosed("chapter_selected"),
                ),
            )
        }
        uiState = uiState.copy(
            isTableOfContentsVisible = false,
            returnPassageSequence = null,
        )
        moveToPassage(targetSequence)
    }

    private fun moveToPassage(targetSequence: Int, isReturn: Boolean = false) {
        returningToAnchor = isReturn
        if (targetSequence !in FIRST_PASSAGE_SEQUENCE..uiState.totalPassageCount) {
            readerTelemetry.navigation.failed()
            uiState = uiState.copy(
                mode = ReaderMode.Idle,
                returnPassageSequence = returnAnchorAfterFailedMove(targetSequence),
            )
            return
        }

        moveToPassageJob?.cancel()
        cancelPaginationLoads()

        val isTargetLoaded = uiState.passages.containsSequence(targetSequence)
        uiState = uiState.copy(
            mode = ReaderMode.MovingTo(
                targetSequence = targetSequence,
                isTargetLoaded = isTargetLoaded,
            ),
        )
        if (isTargetLoaded) return

        val passageRange = passageRangeForTarget(
            targetSequence = targetSequence,
            totalPassageCount = uiState.totalPassageCount,
        )
        moveToPassageJob = viewModelScope.launch {
            try {
                val passages = getPassages(
                    from = passageRange.first,
                    to = passageRange.last,
                ).passages.map(PassageModel::toUiModel)
                val loadedTargetSequence = targetSequence.takeIf { sequence ->
                    passages.any { passage -> passage.sequence == sequence }
                }

                uiState = if (loadedTargetSequence == null) {
                    readerTelemetry.navigation.failed()
                    track(
                        operation = CrashOperation.READER_SEEK_TARGET_MISSING,
                        level = CrashLogLevel.WARN,
                        passageSequence = targetSequence,
                    )
                    uiState.copy(
                        mode = ReaderMode.Idle,
                        returnPassageSequence = returnAnchorAfterFailedMove(targetSequence),
                    )
                } else {
                    uiState.copy(
                        passages = uiState.passages.replaceAll(passages),
                        mode = ReaderMode.MovingTo(
                            targetSequence = loadedTargetSequence,
                            isTargetLoaded = true,
                        ),
                    )
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                readerTelemetry.navigation.failed()
                recordFailure(exception, CrashOperation.READER_SEEK_FAILED, passageSequence = targetSequence)
                uiState = uiState.copy(
                    passageError = PassageLoadError(
                        PassageLoadRequest.Seek(targetSequence, isReturn),
                        exception.apiError("이동할 문단을 불러오지 못했어요."),
                    ),
                    mode = ReaderMode.Idle,
                    returnPassageSequence = returnAnchorAfterFailedMove(targetSequence),
                )
            }
        }
    }

    fun getCommentCollections() {
        if (uiState.commentedSentenceMode !is CommentedSentenceMode.Failed) return
        commentCollectionSession.trackInteraction(
            CommentCollectionAction.LOAD_RETRIED,
            collectionLoadFailure?.let { mapOf("previous_failure_reason" to it) }.orEmpty(),
        )
        loadCommentCollections(CommentCollectionLoadTrigger.RETRY, isRefreshing = false)
    }

    fun selectCommentCollectionFilter(
        filter: CommentedSentenceFilter,
        trigger: CommentCollectionFilterTrigger = CommentCollectionFilterTrigger.TAB,
    ) {
        if (!uiState.isCommentCollectionsVisible || filter == uiState.commentCollectionFilter) return
        commentCollectionSession.onFilterSelected(filter)

        commentCollectionSession.visitId?.let { visitId ->
            trackReaderEvent(
                CommentCollectionFilterSelected(
                    collectionVisitId = visitId,
                    bookId = currentBookId,
                    fromFilter = uiState.commentCollectionFilter,
                    filter = filter,
                    trigger = trigger,
                ),
            )
        }
        loadCommentCollections(CommentCollectionLoadTrigger.FILTER_CHANGE, isRefreshing = false, filter = filter)
    }

    private fun loadCommentCollections(
        trigger: CommentCollectionLoadTrigger,
        isRefreshing: Boolean,
        filter: CommentedSentenceFilter = uiState.commentCollectionFilter,
    ) {
        if (filter == CommentedSentenceFilter.NEW && isNewCommentSheetOpen()) return

        commentCollectionsJob?.cancel()
        collectionLoadFailure = null
        val keepContent = isRefreshing &&
            uiState.commentedSentenceMode in
            listOf(CommentedSentenceMode.Exists, CommentedSentenceMode.None)
        if (!keepContent) {
            uiState = uiState.copy(
                commentCollectionFilter = filter,
                commentedSentenceMode = CommentedSentenceMode.Loading,
                commentedSentences = if (filter == uiState.commentCollectionFilter) {
                    uiState.commentedSentences
                } else {
                    CommentedSentencesUiModel()
                },
            )
        }

        commentCollectionsJob = viewModelScope.launch {
            val visitId = commentCollectionSession.visitId
            val start = TimeSource.Monotonic.markNow()
            var failureReason = "request_failed"
            fun trackLoaded(counts: CommentCollectionLoadCounts?) {
                if (visitId == null || visitId != commentCollectionSession.visitId) return
                trackReaderEvent(
                    CommentCollectionLoaded(
                        collectionVisitId = visitId,
                        bookId = currentBookId,
                        filter = filter,
                        trigger = trigger,
                        durationMillis = start.elapsedNow().inWholeMilliseconds,
                        counts = counts,
                        failureReason = failureReason.takeIf { counts == null },
                    ),
                )
            }
            try {
                val currentPassageId = currentPassageId()
                    ?: run {
                        failureReason = "missing_passage"
                        throw IllegalArgumentException("문단 아이디를 찾지 못했어요")
                    }
                val comments = commentRepository.getCommentedSentences(
                    space = commentSpace,
                    currentPassageId = currentPassageId,
                    filter = filter,
                ).toUiModel()
                currentCoroutineContext().ensureActive()

                uiState = uiState.copy(
                    commentedSentences = comments.copy(
                        sentences = comments.sentences.map { sentence ->
                            sentence.copy(
                                progress = sequenceToProgress(
                                    sequence = sentence.passageSequence,
                                    totalPassageCount = uiState.totalPassageCount,
                                ),
                            )
                        },
                    ),
                    commentedSentenceMode = if (comments.sentences.isNotEmpty()) {
                        CommentedSentenceMode.Exists
                    } else {
                        CommentedSentenceMode.None
                    },
                )
                commentCollectionSession.onLoaded(uiState.commentedSentences.sentences)
                trackLoaded(
                    CommentCollectionLoadCounts(
                        sentenceCount = comments.sentences.size,
                        unreadSentenceCount = comments.sentences.count(CommentedSentenceUiModel::isNewComment),
                        revealRequiredCount = comments.sentences.count(CommentedSentenceUiModel::requiresReveal),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                trackLoaded(null)
                recordFailure(e, CrashOperation.COMMENT_COLLECTION_LOAD_FAILED)
                if (!keepContent) {
                    collectionLoadFailure = failureReason
                    val error = e.apiError("댓글을 불러오지 못했어요.")
                    uiState = uiState.copy(
                        commentedSentenceMode = CommentedSentenceMode.Failed(error),
                    )
                }
            }
        }
    }

    fun completeMoveToPassage(passage: PassageUiModel) {
        val movingTo = uiState.mode as? ReaderMode.MovingTo ?: return
        if (!movingTo.isTargetLoaded || passage.sequence != movingTo.targetSequence) return

        moveToPassageJob = null
        readerTelemetry.navigation.reached(passage.sequence)
        if (returningToAnchor) {
            trackReturn(ReaderReturnAction.COMPLETED, passage.sequence)
        }
        returningToAnchor = false
        if (uiState.returnPassageSequence == passage.sequence) returnAnchor = null
        readingSession.onPassageJumped(
            fromSequence = uiState.readingSequence,
            toSequence = passage.sequence,
        )
        uiState = uiState.copy(
            readingSequence = passage.sequence,
            mode = ReaderMode.Idle,
            returnPassageSequence = uiState.returnPassageSequence
                ?.takeUnless { returnSequence -> returnSequence == passage.sequence },
        )
        positionHasChanged = true
        checkpointPosition(passage, ReadingProgressSyncReason.CHECKPOINT)
        if (commentSpace is CommentSpace.Group) {
            refreshGroupCommentSummaries()
        } else {
            refreshNewCommentStatus()
        }
    }

    fun cancelMoveToPassage(targetSequence: Int) {
        val movingTo = uiState.mode as? ReaderMode.MovingTo ?: return
        if (!movingTo.isTargetLoaded || targetSequence != movingTo.targetSequence) return

        readerTelemetry.navigation.failed()
        track(CrashOperation.READER_SEEK_TARGET_MISSING, CrashLogLevel.WARN, passageSequence = targetSequence)
        moveToPassageJob = null
        returningToAnchor = false
        uiState = uiState.copy(
            mode = ReaderMode.Idle,
            returnPassageSequence = returnAnchorAfterFailedMove(targetSequence),
        )
    }

    fun toggleTextSettingMenu() {
        uiState = uiState.copy(
            isTextSettingMenuExpanded = !uiState.isTextSettingMenuExpanded,
        )
        if (uiState.isTextSettingMenuExpanded) {
            fontSizeAtMenuOpen = uiState.fontSize
            textSettingsInitialFontSize = uiState.fontSize
            settingsDialogState = ReaderSettingsDialogState(viewModelScope)
            readerTelemetry.settingsCloseReason = "system_dismiss"
            readerTelemetry.settings.open()
            trackReaderEvent(TextSettingOpened)
        } else {
            commitFontSizeChange()
        }
    }

    fun dismissTextSettingMenu() {
        commitFontSizeChange(closeReason = readerTelemetry.settingsCloseReason)
        uiState = uiState.copy(
            isTextSettingMenuExpanded = false,
        )
    }

    fun openCommentCollections() {
        commitFontSizeChange(closeReason = "navigation")
        commentCollectionSession.open(
            bookId = currentBookId,
            hasNewComments = uiState.isNewComment,
        )
        readingSession.onCommentCollectionOpened()
        uiState = uiState.copy(
            isCommentCollectionsVisible = true,
            isTextSettingMenuExpanded = false,
        )
        loadCommentCollections(
            CommentCollectionLoadTrigger.INITIAL,
            isRefreshing = false,
            filter = CommentedSentenceFilter.ALL,
        )
    }

    fun dismissCommentCollections() {
        if (!uiState.isCommentCollectionsVisible) return

        commentCollectionSession.end(CommentCollectionEnd.CLOSE)
        commentCollectionsJob?.cancel()
        commentCollectionsJob = null
        uiState = uiState.copy(
            isCommentCollectionsVisible = false,
        )
    }

    fun updateReaderSetting(
        setting: ReaderSetting,
        value: Int,
        beforeChange: (ReaderSettings) -> Unit = {},
    ) = viewerSettings.update(setting, value, beforeChange)

    fun selectReaderTheme(theme: ReaderTheme) {
        viewerSettings.selectTheme(theme)
        commitReaderSettings(ReaderSettingsChangeTrigger.THEME)
    }

    fun selectReaderFont(font: ReaderFont, beforeChange: (ReaderSettings) -> Unit = {}) {
        viewerSettings.selectFont(font, beforeChange = beforeChange)
        commitReaderSettings(ReaderSettingsChangeTrigger.FONT)
    }

    fun fallbackReaderFont(beforeChange: (ReaderSettings) -> Unit = {}) {
        viewerSettings.selectFont(ReaderFont.Default, ReaderFontSelectionOrigin.FALLBACK, beforeChange)
        commitReaderSettings(ReaderSettingsChangeTrigger.FONT_FALLBACK)
    }

    fun resetReaderSettings() {
        readerTelemetry.settings.resetClicked()
        viewerSettings.reset()
        commitReaderSettings(ReaderSettingsChangeTrigger.RESET)
    }

    fun persistReaderSettings() = commitReaderSettings(ReaderSettingsChangeTrigger.ADJUSTMENT)

    private fun commitReaderSettings(trigger: ReaderSettingsChangeTrigger) {
        viewerSettings.persist()
        val target = uiState.readerSettings
        if (committedSettings == target) return
        val changeId = readerTelemetry.settingsChanged(
            committedSettings,
            target,
            committedSettings.layout != target.layout,
        )
        val details = buildMap<String, Any> {
            put("settings_change_id", changeId)
            if (trigger ==
                ReaderSettingsChangeTrigger.FONT_FALLBACK
            ) {
                put("fallback_reason", readerTelemetry.fallbackReason)
            }
        }
        settingsTracker.commit(target, trigger, currentBookId, readingSession.sessionId, details)
        committedSettings = target
    }

    fun openSentenceComments(sentence: SentenceUiModel) {
        val panelThread = commentSheet.uiState?.takeIf { it.openedInPanel }
        if (panelThread?.sentenceId == sentence.sentenceId) {
            commentSheet.setPanelPresentation(sentence.sentenceId, inPanel = false)
        } else if (panelThread?.canSwitchSentence != false) {
            openSentenceComments(sentence, cachedComments = null, openedInPanel = false)
        }
    }

    fun openPanelThread(sentence: SentenceUiModel) {
        if (commentSheet.uiState?.sentenceId == sentence.sentenceId) return
        val cached = panelComments.threads[sentence.sentenceId] as? ReaderPanelThread.Loaded
        openSentenceComments(sentence, cached?.comments, openedInPanel = true)
    }

    fun onPanelThreadShown(sentenceId: Long) {
        commentSheet.setPanelPresentation(sentenceId, inPanel = true)
    }

    fun onCommentPanelToggled(action: CommentPanelAction) {
        commentAnalytics.panelToggled(action)
        if (commentSpace !is CommentSpace.Group) return
        when (action) {
            CommentPanelAction.CLOSE -> commentSheet.onPanelClosed()

            CommentPanelAction.REOPEN -> {
                panelComments.onReopened()
                commentSheet.onPanelReopened()
            }
        }
    }

    private fun openSentenceComments(
        sentence: SentenceUiModel,
        cachedComments: List<CommentUiModel>?,
        openedInPanel: Boolean,
    ) {
        commitFontSizeChange()
        uiState = uiState.copy(isTextSettingMenuExpanded = false)
        commentSheet.open(
            sentence = sentence,
            passageSequence = uiState.passages.findPassageSequenceBySentenceId(sentence.sentenceId),
            cachedComments = cachedComments,
            openedInPanel = openedInPanel,
        )
    }

    fun handlePanelCommentAction(
        sentence: SentenceUiModel,
        commentId: Long,
        action: ReaderPanelCommentAction,
    ) {
        when (action) {
            ReaderPanelCommentAction.Edit -> {
                openPanelThread(sentence)
                commentSheet.startEditing(commentId)
            }

            ReaderPanelCommentAction.Delete -> {
                val cached = panelComments.threads[sentence.sentenceId] as? ReaderPanelThread.Loaded ?: return
                commentSheet.requestPanelDelete(sentence, cached.comments, commentId)
            }

            ReaderPanelCommentAction.Report -> {
                openPanelThread(sentence)
                commentSheet.report(commentId)
            }
        }
    }

    fun togglePanelCommentLike(sentenceId: Long, commentId: Long) {
        if (!isCommentLikeEnabled() || commentSheet.isLikeRequestPending(commentId)) return
        val previous = panelComments.beginLike(sentenceId, commentId) ?: return
        viewModelScope.launch {
            var result: CommentLikeModel? = null
            try {
                if (!isCommentLikeEnabled()) return@launch
                result = commentSheet.submitLike(sentenceId, commentId, !previous.likedByMe, CommentSheetSource.READER)
                if (result == null) panelLikeError = COMMENT_LIKE_ERROR_MESSAGE
            } finally {
                val settled = panelComments.finishLike(sentenceId, previous, result)
                commentSheet.applyPanelLike(sentenceId, settled)
            }
        }
    }

    fun consumePanelLikeError() {
        panelLikeError = null
    }

    fun openSentenceCommentsByCollection(sentence: CommentedSentenceUiModel) {
        commentCollectionSession.onCardClicked()
        commitFontSizeChange()
        uiState = uiState.copy(isTextSettingMenuExpanded = false)
        viewedNewCommentSentenceId = null
        if (uiState.commentCollectionFilter == CommentedSentenceFilter.NEW) {
            commentCollectionsJob?.cancel()
        }
        commentSheet.openFromCollection(
            sentence = sentence,
            collectionVisitId = commentCollectionSession.visitId,
            card = CommentCollectionCardContext(
                filter = uiState.commentCollectionFilter.name.lowercase(),
                position = commentCardPosition(sentence.sentenceId),
                unreadCommentCount = sentence.unreadCommentCount,
                requiresReveal = sentence.requiresReveal,
            ),
        )
    }

    private fun commentCardPosition(sentenceId: Long): Int? =
        (uiState.commentedSentences.sentences.indexOfFirst { it.sentenceId == sentenceId } + 1).takeIf { it > 0 }

    fun dismissCommentSheet() {
        val shouldRefreshNewComments = isNewCommentSheetOpen()
        val viewedSentenceId = viewedNewCommentSentenceId
        viewedNewCommentSentenceId = null
        commentSheet.dismiss()

        if (shouldRefreshNewComments) {
            viewedSentenceId?.let(::removeViewedSentenceFromNewComments)
            loadCommentCollections(CommentCollectionLoadTrigger.SHEET_DISMISS, isRefreshing = true)
        }
    }

    fun onCommentSheetContentsShown(sentenceId: Long) {
        commentSheet.markCommentsShown(sentenceId)?.let {
            commentCollectionSession.onCommentSheetShown(it, commentSheet.collectionFilter)
        }
    }

    fun moveToSelectedComment() {
        readerTelemetry.navigation.superseded()
        val sheet = commentSheet.uiState ?: return
        val targetSequence = sheet.targetPassageSequence ?: return
        val collectionVisitId = commentSheet.collectionVisitId
        val currentSequence = currentReadingSequence()
        val returnSequence = uiState.returnPassageSequence
            ?: currentSequence.takeIf { sequence ->
                sequence in FIRST_PASSAGE_SEQUENCE..uiState.totalPassageCount && sequence != targetSequence
            }
        if (uiState.returnPassageSequence == null) {
            returnAnchor = returnSequence?.let { ReadingReturnAnchor(Uuid.random().toString(), collectionVisitId) }
        }

        trackReaderEvent(
            CommentPassageJumped(
                bookId = currentBookId,
                fromProgress = uiState.readingProgress,
                toProgress = sequenceToProgress(
                    sequence = targetSequence,
                    totalPassageCount = uiState.totalPassageCount,
                ),
                collectionVisitId = collectionVisitId,
                collectionFilter = commentSheet.collectionFilter,
                sentenceId = sheet.sentenceId,
            ),
        )
        commentCollectionSession.end(CommentCollectionEnd.JUMP)
        uiState = uiState.copy(
            isCommentCollectionsVisible = false,
            returnPassageSequence = returnSequence,
        )
        dismissCommentSheet()
        moveToPassage(targetSequence)
    }

    fun returnToReadingAnchor() {
        readerTelemetry.navigation.superseded()
        val targetSequence = uiState.returnPassageSequence ?: return
        trackReaderEvent(
            ReaderPositionReturned(
                bookId = currentBookId,
                savedProgress = uiState.returnProgress ?: return,
                currentProgress = uiState.readingProgress,
                anchor = returnAnchor,
            ),
        )
        moveToPassage(targetSequence, isReturn = true)
    }

    fun onReturnButtonShown() {
        val sequence = uiState.returnPassageSequence ?: return
        val anchor = returnAnchor ?: return
        if (shownReturnAnchorId == anchor.id) return
        shownReturnAnchorId = anchor.id
        trackReturn(ReaderReturnAction.BUTTON_SHOWN, sequence)
    }

    private fun trackReturn(action: ReaderReturnAction, sequence: Int) {
        val anchor = returnAnchor ?: return
        trackReaderEvent(ReaderReturnEvent(action, currentBookId, anchor, sequence))
    }

    private fun commitFontSizeChange(closeSettings: Boolean = true, closeReason: String = "dismiss") {
        commitReaderSettings(
            if (closeSettings) ReaderSettingsChangeTrigger.DISMISS else ReaderSettingsChangeTrigger.BACKGROUND,
        )
        if (closeSettings) {
            textSettingsInitialFontSize?.let {
                trackReaderEvent(
                    TextSettingClosed(
                        currentBookId,
                        fontSizeChanged = it != uiState.fontSize,
                        details = readerTelemetry.settings.close(closeReason),
                    ),
                )
            }
            textSettingsInitialFontSize = null
            settingsDialogState = ReaderSettingsDialogState(viewModelScope)
        }
        val fromFontSize = fontSizeAtMenuOpen ?: return
        fontSizeAtMenuOpen = null
        if (fromFontSize == uiState.fontSize) return

        trackReaderEvent(
            FontSizeChanged(
                fromFontSize = fromFontSize,
                fontSize = uiState.fontSize,
            ),
        )
    }

    fun onCommentSentenceRevealed(sentence: CommentedSentenceUiModel, trigger: CommentSentenceRevealTrigger) {
        commentCollectionSession.onSentenceRevealed(
            buildMap {
                put("sentence_id", sentence.sentenceId)
                put("trigger", trigger.value)
                commentCardPosition(sentence.sentenceId)?.let { put("card_position", it) }
            },
        )
    }

    fun onSpoilerExposure(action: CommentCollectionAction) {
        commentCollectionSession.onSpoilerExposure(action)
    }

    private fun trackReadingPositionCleared(clearedBy: ReadingPositionClearedBy) {
        if (uiState.returnPassageSequence == null) return
        returnAnchor = null
        returningToAnchor = false

        trackReaderEvent(
            ReaderPositionCleared(
                bookId = currentBookId,
                clearedBy = clearedBy,
            ),
        )
    }

    private fun returnAnchorAfterFailedMove(targetSequence: Int): Int? =
        uiState.returnPassageSequence?.takeIf { returnSequence ->
            returnSequence == targetSequence
        }

    private fun handleCommentsViewed(sentenceId: Long) {
        if (isNewCommentSheetOpen()) {
            viewedNewCommentSentenceId = sentenceId
            refreshNewCommentStatus()
            return
        }
        markCommentsViewed(sentenceId)
    }

    private fun markCommentsViewed(sentenceId: Long) {
        uiState = uiState.copy(
            commentedSentences = uiState.commentedSentences.markCommentsViewed(sentenceId),
        )
        refreshNewCommentStatus()
    }

    private fun isNewCommentSheetOpen(): Boolean = uiState.isCommentCollectionsVisible &&
        uiState.commentCollectionFilter == CommentedSentenceFilter.NEW &&
        commentSheet.uiState?.source == CommentSheetSource.COMMENT_COLLECTION

    private fun removeViewedSentenceFromNewComments(sentenceId: Long) {
        val currentSentences = uiState.commentedSentences
        val updatedSentences = currentSentences.copy(
            sentences = currentSentences.sentences.filterNot { it.sentenceId == sentenceId },
        )
        if (updatedSentences.sentences.size != currentSentences.sentences.size) {
            commentCollectionSession.trackInteraction(
                CommentCollectionAction.VIEWED_SENTENCE_REMOVED,
                mapOf("sentence_id" to sentenceId, "remaining_sentence_count" to updatedSentences.sentences.size),
            )
        }
        uiState = uiState.copy(
            commentedSentences = updatedSentences,
            commentedSentenceMode = if (
                uiState.commentedSentenceMode == CommentedSentenceMode.Exists &&
                updatedSentences.sentences.isEmpty()
            ) {
                CommentedSentenceMode.Loading
            } else {
                uiState.commentedSentenceMode
            },
        )
    }

    private fun refreshNewCommentStatus() {
        val currentPassageId = currentPassageId() ?: return

        newCommentCountJob?.cancel()
        newCommentCountJob = viewModelScope.launch {
            try {
                val newCommentCount = commentRepository.getNewCommentCount(
                    space = commentSpace,
                    currentPassageId = currentPassageId,
                ).newCommentCount
                currentCoroutineContext().ensureActive()
                if (currentPassageId() != currentPassageId) return@launch
                uiState = uiState.copy(newCommentCount = newCommentCount)
                if (uiState.isNewComment) readingSession.onNewCommentBadgeShown()
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(exception, CrashOperation.NEW_COMMENT_STATUS_LOAD_FAILED)
                // 새 댓글 강조 조회 실패가 본문 읽기를 막아서는 안 된다.
            }
        }
    }

    private fun refreshGroupCommentSummaries(waitMillis: Long = 0L) {
        if (commentSpace !is CommentSpace.Group || uiState.loadState != ReaderLoadState.Success) return
        val passageSequence = currentReadingSequence()
        groupCommentSummaryJob?.cancel()
        newCommentCountJob?.cancel()
        groupCommentSummaryJob = viewModelScope.launch {
            delay(waitMillis)
            if (currentReadingSequence() != passageSequence) return@launch
            refreshNewCommentStatus()
            refreshLoadedPassageCommentCounts(passageSequence)
        }
    }

    fun onScreenStarted() {
        val isReturning = hasScreenStarted && !isScreenStarted
        hasScreenStarted = true
        isScreenStarted = true
        readerTelemetry.foreground(true)
        startReadingSessionIfReady()
        commentCollectionSession.resume()
        if (isReturning && commentSpace is CommentSpace.Group && uiState.loadState == ReaderLoadState.Success) {
            refreshGroupCommentSummaries()
            if (uiState.isCommentCollectionsVisible) {
                loadCommentCollections(CommentCollectionLoadTrigger.FOREGROUND, isRefreshing = true)
            }
        }
        if (commentNotificationJob?.isActive != true) {
            commentNotificationJob = viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
                notifications.events.collect { notification ->
                    if (notification.space == commentSpace && uiState.loadState == ReaderLoadState.Success) {
                        refreshComments(notification)
                    }
                }
            }
        }
    }

    private suspend fun refreshComments(notification: CommentNotification) {
        panelComments.refresh(notification.sentenceId)
        commentSheet.refresh(notification.sentenceId)
        refreshNewCommentStatus()
        if (uiState.isCommentCollectionsVisible) {
            loadCommentCollections(CommentCollectionLoadTrigger.NOTIFICATION, isRefreshing = true)
        }
        refreshLoadedPassageCommentCounts(notification.passageSequence)
    }

    private suspend fun refreshLoadedPassageCommentCounts(passageSequence: Int) {
        val loadedPassage = uiState.passages.findBySequence(passageSequence) ?: return
        val countsBeforeRefresh = loadedPassage.sentences.associate { it.sentenceId to it.commentCount }

        try {
            val passages = getPassages(
                from = passageSequence,
                to = passageSequence,
            ).passages
            currentCoroutineContext().ensureActive()
            var updated = uiState.passages
            passages.flatMap { it.sentences }.forEach { sentence ->
                val localCount = updated.findSentence(sentence.sentenceId)?.commentCount ?: return@forEach
                if (localCount != sentence.commentCount && localCount == countsBeforeRefresh[sentence.sentenceId]) {
                    updated = updated.updateCommentCount(sentence.sentenceId, sentence.commentCount)
                }
            }
            uiState = uiState.copy(passages = updated)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            recordFailure(
                exception,
                CrashOperation.COMMENT_REFRESH_FAILED,
                passageSequence = passageSequence,
            )
        }
    }

    fun onScreenStopped() {
        isScreenStarted = false
        if (commentSpace is CommentSpace.Group) {
            groupCommentSummaryJob?.cancel()
            newCommentCountJob?.cancel()
        }
        readerTelemetry.foreground(false)
        commentNotificationJob?.cancel()
        commentNotificationJob = null
        commitFontSizeChange(closeSettings = false)
        if (uiState.isTextSettingMenuExpanded) {
            fontSizeAtMenuOpen = uiState.fontSize
        }
        commentCollectionSession.pause()
        readingSession.end(
            progress = uiState.readingProgress,
            endedBy = ReaderSessionEnd.BACKGROUND,
        )
        saveReadingProgress(ReaderSessionEnd.BACKGROUND)
    }

    fun exitReader(onComplete: () -> Unit) {
        finishReadingSession()
        saveReadingProgress(ReaderSessionEnd.BACK) {
            commentSheet.onReaderClosed()
            onComplete()
        }
    }

    private fun finishReadingSession() {
        commitFontSizeChange(closeReason = "reader_exit")
        readerTelemetry.foreground(false, "reader_exit")
        readerTelemetry.navigation.exited()
        readerTelemetry.rendering.exited()
        readingSession.end(
            progress = uiState.readingProgress,
            endedBy = ReaderSessionEnd.BACK,
        )
    }

    private fun startReadingSessionIfReady() {
        val bookId = currentBookId ?: return
        if (!isScreenStarted || uiState.loadState != ReaderLoadState.Success) return

        readingSession.start(
            bookId = bookId,
            bookTitle = uiState.title,
            readingSequence = uiState.readingSequence,
            progress = uiState.readingProgress,
        )
        readerTelemetry.startSession(readingSession.sessionId)
        if (uiState.isNewComment) readingSession.onNewCommentBadgeShown()
    }

    fun tickTelemetry() = readerTelemetry.tick(readingSession.engagementProperties())

    private fun cancelPaginationLoads() {
        pagingJob?.cancel()
        pagingJob = null
        uiState = uiState.copy(isLoadingMorePassages = false, passageError = null)
    }

    private fun chapterSequenceFor(passageSequence: Int?): Int? = passageSequence?.let { sequence ->
        uiState.chapters.firstOrNull { chapter ->
            sequence in chapter.startPassageSequence..chapter.endPassageSequence
        }?.sequence
    }

    private fun track(
        operation: CrashOperation,
        level: CrashLogLevel = CrashLogLevel.INFO,
        passageSequence: Int? = readingSequenceOrNull(),
        chapterSequence: Int? = null,
        itemCount: Int? = null,
    ) {
        crashReporter.track(
            level = level,
            context = readerContext(
                operation = operation,
                passageSequence = passageSequence,
                chapterSequence = chapterSequence,
                itemCount = itemCount,
            ),
        )
    }

    private fun recordFailure(
        exception: Exception,
        operation: CrashOperation,
        passageSequence: Int? = readingSequenceOrNull(),
    ) {
        crashReporter.recordException(
            throwable = exception,
            context = readerContext(
                operation = operation,
                passageSequence = passageSequence,
            ),
        )
    }

    private fun readingSequenceOrNull(): Int? = uiState.readingSequence.takeIf { it > 0 }

    private fun currentReadingSequence(): Int = uiState.readingSequence
        .takeIf { sequence -> sequence in FIRST_PASSAGE_SEQUENCE..uiState.totalPassageCount }
        ?: uiState.passages.firstSequence
        ?: 0

    private fun currentPassageId(): Long? = uiState.passages
        .findBySequence(currentReadingSequence())
        ?.passageId

    private suspend fun getReaderDetail(): ReaderDetail = when (val target = readerTarget) {
        is ReaderTarget.Group -> {
            val detail = groupRepository.getGroupDetail(groupId = target.id)
            commentSheet.setAiParticipants(detail.aiParticipants)
            ReaderDetail(
                bookId = detail.book.bookId,
                title = detail.book.title,
                authors = detail.book.authors,
                passageCount = detail.book.passageCount,
                myProgress = detail.myProgress,
            )
        }

        is ReaderTarget.PublicRoom -> {
            publicRoomRepository.visitPublicRoom(publicRoomId = target.id)
            val detail = publicRoomRepository.getPublicRoomDetail(publicRoomId = target.id).publicRoom
            ReaderDetail(
                bookId = detail.book.bookId,
                title = detail.book.title,
                authors = detail.book.authors,
                passageCount = detail.book.passageCount,
                myProgress = detail.myProgress,
            )
        }
    }

    private suspend fun getPassages(
        from: Int,
        to: Int,
    ): PassagesModel = when (val target = readerTarget) {
        is ReaderTarget.Group -> readerRepository.getPassages(
            groupId = target.id,
            from = from,
            to = to,
        )

        is ReaderTarget.PublicRoom -> publicRoomRepository.getPassages(
            publicRoomId = target.id,
            from = from,
            to = to,
        )
    }

    private fun readerContext(
        operation: CrashOperation,
        passageSequence: Int?,
        chapterSequence: Int? = null,
        itemCount: Int? = null,
    ) = CrashContext(
        screen = when (readerTarget) {
            is ReaderTarget.Group -> TrackedScreen.READER
            is ReaderTarget.PublicRoom -> TrackedScreen.PUBLIC_ROOM_READER
        },
        operation = operation,
        bookId = currentBookId,
        publicRoomId = publicRoomId,
        groupId = (readerTarget as? ReaderTarget.Group)?.id,
        readingSpace = readingSpace,
        chapterSequence = chapterSequence ?: chapterSequenceFor(passageSequence),
        passageSequence = passageSequence,
        itemCount = itemCount,
    )

    companion object {
        private const val COMMENT_SUMMARY_SETTLE_MILLIS = 350L
        private const val NOTIFICATION_OPENED_KEY = "notificationCommentOpened"

        fun readerViewModelFactory(
            readerTarget: ReaderTarget,
            bookRepository: BookRepository,
            groupRepository: GroupRepository,
            publicRoomRepository: PublicRoomRepository,
            readerRepository: ReaderRepository,
            readerPreferences: ReaderPreferences,
            commentRepository: CommentRepository,
            crashReporter: CrashReporter,
            analyticsTracker: AnalyticsTracker,
            notifications: AppNotifications,
            isCommentLikeEnabled: () -> Boolean,
            progressPersistence: ReaderProgressPersistence,
            commentTarget: ReaderCommentTarget? = null,
            notificationOpenId: String? = null,
            aiQuestionRetryStore: AiQuestionRetryStore? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                ReaderViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    readerTarget = readerTarget,
                    bookRepository = bookRepository,
                    groupRepository = groupRepository,
                    publicRoomRepository = publicRoomRepository,
                    readerRepository = readerRepository,
                    readerPreferences = readerPreferences,
                    commentRepository = commentRepository,
                    crashReporter = crashReporter,
                    analyticsTracker = analyticsTracker,
                    notifications = notifications,
                    isCommentLikeEnabled = isCommentLikeEnabled,
                    progressPersistence = progressPersistence,
                    commentTarget = commentTarget,
                    notificationOpenId = notificationOpenId,
                    aiQuestionRetryStore = aiQuestionRetryStore,
                )
            }
        }
    }
}

private data class ReaderDetail(
    val bookId: Long,
    val title: String,
    val authors: List<String>,
    val passageCount: Int,
    val myProgress: MyProgressModel?,
)
