package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.analytics.CommentCollectionCardContext
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.analytics.CommentSheetSource
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.local.AiQuestionRetryStore
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.AiReplyLookupResult
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentLikeModel
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.model.CommentUiModel
import com.yeobaek.feature.reader.model.CommentedSentenceUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.feature.reader.model.toUiModel
import com.yeobaek.feature.reader.model.toggleLikeOptimistically
import com.yeobaek.feature.reader.model.withLikeFrom
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

const val COMMENT_LIKE_ERROR_MESSAGE = "좋아요를 변경하지 못했습니다."

class CommentSheetController(
    private val savedStateHandle: SavedStateHandle,
    private val commentSpace: CommentSpace,
    private val commentRepository: CommentRepository,
    private val crashReporter: CrashReporter,
    private val scope: CoroutineScope,
    private val crashContext: (operation: CrashOperation, sentenceId: Long, itemCount: Int?) -> CrashContext,
    private val onCommentCountChanged: (sentenceId: Long, commentCount: Int) -> Unit,
    private val onCommentsViewed: (sentenceId: Long) -> Unit,
    private val onCommentsUpdated: (sentenceId: Long, comments: List<CommentUiModel>) -> Unit,
    private val onLikeUpdated: (sentenceId: Long, comment: CommentUiModel) -> Unit,
    private val analytics: CommentSheetAnalytics,
    private val isCommentLikeEnabled: () -> Boolean,
    private val isPanelLikePending: (Long) -> Boolean,
    aiQuestionRetryStore: AiQuestionRetryStore? = null,
    private val panelCommentsFor: (Long) -> List<CommentUiModel>? = { null },
    private val onAiReplyOutsideSheet: (Long, Long, AiReplyLookupResult) -> Int? = { _, _, _ -> null },
) {
    var uiState by mutableStateOf<CommentSheetUiState?>(null)
        private set

    private var loadJob: Job? = null
    private var didSubmitInSheet = false
    private var refreshPending = false
    private var sheetVersion = 0L
    private val composeStarts = mutableSetOf<Pair<String?, CommentPresentation>>()
    private val likeRequests = mutableSetOf<Long>()
    private val submissionSavedState = CommentSubmissionSavedState(savedStateHandle)
    private val aiReplyRequests = ReaderAiReplyRequests(scope, commentRepository::awaitAiReply, ::applyAiReplyResult)
    private val aiQuestionRetry =
        ReaderAiQuestionRetry(scope, commentRepository, aiQuestionRetryStore, ::recordFailure)
    private var activeAiParticipants by mutableStateOf<List<AiParticipantModel>>(emptyList())
    private var panelClosed = false
    private var panelCloseVersion = 0L
    private var leavingReader = false

    val waitingAiQuestionIds: Set<Long>
        get() = aiReplyRequests.waitingQuestionIds

    val aiQuestionRetryUiState: AiQuestionRetryUiState
        get() = AiQuestionRetryUiState(
            participantIds = activeAiParticipants.map { it.aiParticipantId }.toSet(),
            retryingQuestionIds = aiQuestionRetry.retryingQuestionIds,
        )

    val pendingRestoreSentenceId: Long?
        get() = savedStateHandle[SHEET_SENTENCE_ID_KEY]

    val pendingRestorePassageSequence: Int?
        get() = savedStateHandle[SHEET_PASSAGE_SEQUENCE_KEY]

    val collectionVisitId: String?
        get() = savedStateHandle[SHEET_COLLECTION_VISIT_KEY]

    val collectionFilter: String?
        get() = savedStateHandle[SHEET_COLLECTION_FILTER_KEY]

    fun setAiParticipants(participants: List<AiParticipantModel>) {
        activeAiParticipants = if (commentSpace is CommentSpace.Group) participants else emptyList()
        val sheet = uiState ?: return
        uiState = sheet.copy(
            aiParticipants = activeAiParticipants,
            questionTargetAiParticipantId = availableAiParticipantId(sheet.questionTargetAiParticipantId),
        )
        persistDraft()
    }

    fun selectAiQuestionTarget(aiParticipantId: Long?) {
        val sheet = uiState?.takeIf { it.canSelectAiQuestionTarget } ?: return
        if (aiParticipantId == sheet.questionTargetAiParticipantId ||
            aiParticipantId != availableAiParticipantId(aiParticipantId)
        ) {
            return
        }
        uiState = sheet.copy(
            questionTargetAiParticipantId = aiParticipantId,
            submission = sheet.submission.afterInputChanged(),
        )
        persistDraft()
    }

    fun open(
        sentence: SentenceUiModel,
        passageSequence: Int?,
        scrollToLatest: Boolean = false,
        source: CommentSheetSource = CommentSheetSource.READER,
        cachedComments: List<CommentUiModel>? = null,
        openedInPanel: Boolean = false,
    ) {
        open(
            sentenceId = sentence.sentenceId,
            sentenceContent = sentence.content,
            itemCount = sentence.commentCount,
            passageSequence = passageSequence,
            targetPassageSequence = null,
            hasNewComments = null,
            scrollToLatest = scrollToLatest,
            source = source,
            cachedComments = cachedComments,
            openedInPanel = openedInPanel,
        )
    }

    fun openFromCollection(
        sentence: CommentedSentenceUiModel,
        collectionVisitId: String?,
        card: CommentCollectionCardContext,
    ) {
        open(
            sentenceId = sentence.sentenceId,
            sentenceContent = sentence.content,
            itemCount = sentence.commentCount,
            passageSequence = sentence.passageSequence,
            targetPassageSequence = sentence.passageSequence,
            hasNewComments = sentence.isNewComment(),
            source = CommentSheetSource.COMMENT_COLLECTION,
            collectionVisitId = collectionVisitId,
            collectionCard = card,
        )
    }

    fun restore(sentence: SentenceUiModel) {
        if (uiState != null || sentence.sentenceId != pendingRestoreSentenceId) return

        uiState = CommentSheetUiState(
            sentenceId = sentence.sentenceId,
            sentenceContent = sentence.content,
            source =
                CommentSheetSource.entries.firstOrNull { it.value == savedStateHandle.get<String>(SHEET_SOURCE_KEY) }
                    ?: sheetSourceOf(savedStateHandle[SHEET_TARGET_PASSAGE_SEQUENCE_KEY]),
            targetPassageSequence = savedStateHandle[SHEET_TARGET_PASSAGE_SEQUENCE_KEY],
            input = savedStateHandle.get<String>(SHEET_INPUT_KEY).orEmpty(),
            submission = submissionSavedState.restore(),
            editingCommentId = savedStateHandle[SHEET_EDITING_COMMENT_ID_KEY],
            scrollToLatestPending = savedStateHandle[SHEET_SCROLL_TO_LATEST_KEY] ?: false,
            isLoading = true,
            openedInPanel = savedStateHandle[SHEET_OPENED_IN_PANEL_KEY] ?: false,
            aiParticipants = activeAiParticipants,
            questionTargetAiParticipantId = availableAiParticipantId(savedStateHandle[SHEET_AI_TARGET_KEY]),
        )
        persistDraft()
        loadComments(sentence.sentenceId)
    }

    fun setPanelPresentation(sentenceId: Long, inPanel: Boolean) {
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId && it.openedInPanel != inPanel } ?: return
        uiState = sheet.copy(openedInPanel = inPanel)
        savedStateHandle[SHEET_OPENED_IN_PANEL_KEY] = inPanel
    }

    fun retryLoad() {
        val sheet = uiState ?: return
        if (sheet.isLoading ||
            sheet.isSubmitting ||
            sheet.isDeleting ||
            sheet.loadError?.canRetry == false
        ) {
            return
        }

        uiState = sheet.copy(
            isLoading = true,
            loadError = null,
        )
        loadComments(sheet.sentenceId)
    }

    fun refresh(sentenceId: Long) {
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId } ?: return
        if (sheet.isSubmitting || sheet.isDeleting) {
            refreshPending = true
            return
        }
        cancelLoad()
        loadComments(sentenceId, isRefresh = true)
    }

    fun onPanelClosed() {
        panelClosed = true
        panelCloseVersion++
        aiReplyRequests.cancelAll()
        if (uiState?.openedInPanel == true) cancelLoad()
    }

    fun onPanelReopened() {
        panelClosed = false
        uiState?.takeIf { it.openedInPanel }?.let { refresh(it.sentenceId) }
    }

    fun onReaderClosed() {
        leavingReader = true
        aiReplyRequests.cancelAll()
    }

    fun consumeScrollToLatest(sentenceId: Long) {
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId } ?: return
        uiState = sheet.copy(scrollToLatestPending = false)
        savedStateHandle.remove<Boolean>(SHEET_SCROLL_TO_LATEST_KEY)
    }

    private fun open(
        sentenceId: Long,
        sentenceContent: String,
        itemCount: Int,
        passageSequence: Int?,
        targetPassageSequence: Int?,
        hasNewComments: Boolean?,
        scrollToLatest: Boolean = false,
        source: CommentSheetSource,
        collectionVisitId: String? = null,
        collectionCard: CommentCollectionCardContext? = null,
        cachedComments: List<CommentUiModel>? = null,
        openedInPanel: Boolean = false,
    ) {
        cancelLoad()
        didSubmitInSheet = false
        refreshPending = false
        composeStarts.clear()
        track(
            operation = CrashOperation.COMMENT_SHEET_OPENED,
            sentenceId = sentenceId,
            itemCount = itemCount,
        )
        analytics.sheetOpened(
            sentenceId = sentenceId,
            passageSequence = targetPassageSequence,
            commentCount = itemCount,
            source = source,
            hasNewComments = hasNewComments,
            collectionVisitId = collectionVisitId,
            collectionCard = collectionCard,
        )
        uiState = CommentSheetUiState(
            sentenceId = sentenceId,
            sentenceContent = sentenceContent,
            source = source,
            targetPassageSequence = targetPassageSequence,
            comments = cachedComments.orEmpty(),
            scrollToLatestPending = scrollToLatest,
            isLoading = cachedComments == null,
            openedInPanel = openedInPanel,
            aiParticipants = activeAiParticipants,
        )
        sheetVersion++
        savedStateHandle[SHEET_SENTENCE_ID_KEY] = sentenceId
        savedStateHandle[SHEET_SOURCE_KEY] = source.value
        savedStateHandle[SHEET_OPENED_IN_PANEL_KEY] = openedInPanel
        savedStateHandle[SHEET_COLLECTION_VISIT_KEY] = collectionVisitId
        savedStateHandle[SHEET_COLLECTION_FILTER_KEY] = collectionCard?.filter
        savedStateHandle[SHEET_UNREAD_COUNT_KEY] = collectionCard?.unreadCommentCount
        savedStateHandle[SHEET_COMMENTS_SHOWN_KEY] = false
        savedStateHandle[SHEET_SCROLL_TO_LATEST_KEY] = scrollToLatest
        if (passageSequence == null) {
            savedStateHandle.remove<Int>(SHEET_PASSAGE_SEQUENCE_KEY)
        } else {
            savedStateHandle[SHEET_PASSAGE_SEQUENCE_KEY] = passageSequence
        }
        if (targetPassageSequence == null) {
            savedStateHandle.remove<Int>(SHEET_TARGET_PASSAGE_SEQUENCE_KEY)
        } else {
            savedStateHandle[SHEET_TARGET_PASSAGE_SEQUENCE_KEY] = targetPassageSequence
        }
        persistDraft()

        loadComments(sentenceId, isRefresh = cachedComments != null)
    }

    private fun loadComments(sentenceId: Long, isRefresh: Boolean = false) {
        loadJob = scope.launch {
            try {
                val comments = commentRepository.getComments(
                    space = commentSpace,
                    sentenceId = sentenceId,
                ).comments.map(CommentModel::toUiModel)
                currentCoroutineContext().ensureActive()
                if (uiState?.sentenceId != sentenceId) return@launch

                val visibleComments = visibleCommentsAfterAiRetry(sentenceId, comments)
                updateSheet(
                    sentenceId = sentenceId,
                    isWaiting = { sheet -> isRefresh || sheet.isLoading },
                ) { sheet ->
                    sheet.withCommentsLoaded(visibleComments)
                }
                if (isRefresh) onCommentCountChanged(sentenceId, visibleComments.size)
                onCommentsViewed(sentenceId)
                track(
                    operation = CrashOperation.COMMENTS_LOADED,
                    sentenceId = sentenceId,
                    itemCount = comments.size,
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(
                    exception = exception,
                    operation = CrashOperation.COMMENT_SHEET_LOAD_FAILED,
                    sentenceId = sentenceId,
                )
                val error = exception.apiError("댓글을 불러오지 못했어요.")
                updateSheet(
                    sentenceId = sentenceId,
                    isWaiting = { sheet -> isRefresh || sheet.isLoading || sheet.loadError != null },
                ) { sheet ->
                    sheet.copy(
                        isLoading = false,
                        loadError = error,
                    )
                }
            }
        }
    }

    fun markCommentsShown(sentenceId: Long): String? {
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId } ?: return null
        if (sheet.isLoading || sheet.loadError != null) return null
        if (savedStateHandle.get<Boolean>(SHEET_COMMENTS_SHOWN_KEY) == true) return null

        savedStateHandle[SHEET_COMMENTS_SHOWN_KEY] = true
        analytics.contentsShown(sheet, collectionVisitId, collectionFilter, savedStateHandle[SHEET_UNREAD_COUNT_KEY])
        return collectionVisitId
    }

    fun dismiss() {
        cancelLoad()
        refreshPending = false
        uiState?.takeUnless { it.openedInPanel }?.let { aiReplyRequests.cancelSentence(it.sentenceId) }
        uiState?.takeUnless { it.isPanelDeleteOnly }?.let { sheet ->
            analytics.sheetClosed(
                commentCount = sheet.comments.size,
                // 댓글을 불러오지 못한 시트는 남의 댓글 수를 알 수 없으므로 보내지 않는다.
                othersCommentCount = sheet.comments
                    .count { comment -> !comment.isMine }
                    .takeUnless { sheet.isLoading || sheet.loadError != null },
                didSubmit = didSubmitInSheet,
                sentenceId = sheet.sentenceId,
                source = sheet.source,
                commentsShown = savedStateHandle.get<Boolean>(SHEET_COMMENTS_SHOWN_KEY) == true,
                collectionVisitId = savedStateHandle[SHEET_COLLECTION_VISIT_KEY],
                collectionFilter = savedStateHandle[SHEET_COLLECTION_FILTER_KEY],
            )
        }
        uiState = null
        savedStateHandle.remove<Long>(SHEET_SENTENCE_ID_KEY)
        savedStateHandle.remove<String>(SHEET_SOURCE_KEY)
        savedStateHandle.remove<Boolean>(SHEET_OPENED_IN_PANEL_KEY)
        savedStateHandle.remove<String>(SHEET_COLLECTION_VISIT_KEY)
        savedStateHandle.remove<String>(SHEET_COLLECTION_FILTER_KEY)
        savedStateHandle.remove<Int>(SHEET_UNREAD_COUNT_KEY)
        savedStateHandle.remove<Boolean>(SHEET_COMMENTS_SHOWN_KEY)
        savedStateHandle.remove<Int>(SHEET_PASSAGE_SEQUENCE_KEY)
        savedStateHandle.remove<Int>(SHEET_TARGET_PASSAGE_SEQUENCE_KEY)
        savedStateHandle.remove<String>(SHEET_INPUT_KEY)
        savedStateHandle.remove<Long>(SHEET_AI_TARGET_KEY)
        submissionSavedState.clear()
        savedStateHandle.remove<Long>(SHEET_EDITING_COMMENT_ID_KEY)
        savedStateHandle.remove<Boolean>(SHEET_SCROLL_TO_LATEST_KEY)
    }

    fun updateInput(input: String) {
        val sheet = uiState ?: return
        if (sheet.isSubmitting) return

        uiState = sheet.copy(
            input = input,
            submission = sheet.submission.afterInputChanged(),
        )
        persistDraft()
    }

    fun startComposing(sentenceId: Long, presentation: CommentPresentation) {
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId && !it.isPanelDeleteOnly } ?: return
        if (sheet.editingCommentId != null || sheet.isSubmitting || sheet.isDeleting) return
        val context = analytics.activeReadingSessionId to presentation
        if (composeStarts.add(context)) analytics.composeStarted(sheet, presentation)
    }

    fun startEditing(commentId: Long) {
        if (commentId in aiQuestionRetry.retryingQuestionIds) return
        val sheet = uiState ?: return
        if (sheet.isSubmitting || sheet.isDeleting || sheet.submission is CommentSubmissionState.AwaitingResult) return
        val comment = sheet.findMyComment(commentId) ?: return

        track(
            operation = CrashOperation.COMMENT_EDIT_STARTED,
            sentenceId = sheet.sentenceId,
        )
        analytics.editStarted(commentId = comment.commentId)
        uiState = sheet.copy(
            input = comment.content,
            editingCommentId = comment.commentId,
            deletingCommentId = null,
            submission = CommentSubmissionState.Idle,
            deleteErrorMessage = null,
        )
        persistDraft()
    }

    fun cancelEditing() {
        val sheet = uiState ?: return
        if (sheet.isSubmitting) return
        if (sheet.editingCommentId != null) {
            analytics.editCanceled()
        }

        uiState = sheet.copy(
            input = "",
            editingCommentId = null,
            submission = sheet.submission.afterInputChanged(),
        )
        persistDraft()
    }

    fun requestDelete(commentId: Long) {
        if (commentId in aiQuestionRetry.retryingQuestionIds) return
        val sheet = uiState ?: return
        if (sheet.isSubmitting || sheet.isDeleting) return
        if (sheet.findMyComment(commentId) == null) return

        analytics.deleteRequested(commentId = commentId)
        uiState = sheet.copy(
            deletingCommentId = commentId,
            deleteErrorMessage = null,
        )
    }

    fun requestPanelDelete(sentence: SentenceUiModel, comments: List<CommentUiModel>, commentId: Long) {
        if (commentId in aiQuestionRetry.retryingQuestionIds) return
        if (uiState?.canSwitchSentence == false || comments.none { it.commentId == commentId && it.isMine }) return

        dismiss()
        sheetVersion++
        uiState = CommentSheetUiState(
            sentenceId = sentence.sentenceId,
            sentenceContent = sentence.content,
            comments = comments,
            openedInPanel = true,
            isPanelDeleteOnly = true,
        )
        requestDelete(commentId)
    }

    fun cancelDelete() {
        val sheet = uiState ?: return
        if (sheet.isDeleting) return
        if (sheet.deletingCommentId != null) {
            analytics.deleteCanceled()
        }

        if (sheet.isPanelDeleteOnly) {
            dismiss()
            return
        }

        uiState = sheet.copy(
            deletingCommentId = null,
            deleteErrorMessage = null,
        )
    }

    fun confirmDelete() {
        val sheet = uiState ?: return
        val commentId = sheet.deletingCommentId ?: return
        if (sheet.isDeleting || sheet.isSubmitting) return
        if (sheet.findMyComment(commentId) == null) return
        val requestSheetVersion = sheetVersion

        prepareMutation()

        uiState = sheet.copy(
            isDeleting = true,
            deleteErrorMessage = null,
        )
        track(
            operation = CrashOperation.COMMENT_DELETE_STARTED,
            sentenceId = sheet.sentenceId,
            itemCount = sheet.comments.size,
        )

        scope.launch {
            try {
                commentRepository.deleteComment(commentId)

                val updated = updateSheet(
                    sentenceId = sheet.sentenceId,
                    isWaiting = { currentSheet -> sheetVersion == requestSheetVersion && currentSheet.isDeleting },
                ) { currentSheet ->
                    currentSheet.withCommentDeleted(commentId)
                }
                val commentCount = updated?.comments?.size ?: sheet.comments.count { it.commentId != commentId }
                onCommentCountChanged(sheet.sentenceId, commentCount)
                track(
                    operation = CrashOperation.COMMENT_DELETE_SUCCEEDED,
                    sentenceId = sheet.sentenceId,
                    itemCount = commentCount,
                )
                analytics.deleted(result = EventResult.SUCCESS)
                val lastPanelCommentDeleted = updated?.openedInPanel == true && commentCount == 0
                if (updated?.isPanelDeleteOnly == true || lastPanelCommentDeleted) {
                    dismiss()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(
                    exception = exception,
                    operation = CrashOperation.COMMENT_DELETE_FAILED,
                    sentenceId = sheet.sentenceId,
                )
                analytics.deleted(result = EventResult.FAILURE)
                updateSheet(
                    sentenceId = sheet.sentenceId,
                    isWaiting = { currentSheet -> sheetVersion == requestSheetVersion && currentSheet.isDeleting },
                ) { currentSheet ->
                    currentSheet.copy(
                        isDeleting = false,
                        deleteErrorMessage = exception.apiError("댓글을 삭제하지 못했어요.").message,
                    )
                }
            } finally {
                refreshAfterMutation(sheet.sentenceId)
            }
        }
    }

    fun submit(presentation: CommentPresentation) {
        val sheet = uiState ?: return
        val content = sheet.input.trim()
        if (
            content.isEmpty() ||
            sheet.isLoading ||
            sheet.loadError != null ||
            !sheet.submission.canSubmit ||
            sheet.isDeleting
        ) {
            return
        }
        val editingCommentId = sheet.editingCommentId
        val requestSheetVersion = sheetVersion
        val readingSessionId = analytics.activeReadingSessionId
        val submission = CommentSubmissionState.Submitting(
            content,
            sheet.comments.map {
                it.commentId
            },
            editingCommentId,
            questionTargetAiParticipantId = sheet.questionTargetAiParticipantId.takeIf { editingCommentId == null },
        )

        prepareMutation()

        uiState = sheet.copy(
            submission = submission,
        )
        persistDraft()
        track(
            operation = CrashOperation.COMMENT_SAVE_STARTED,
            sentenceId = sheet.sentenceId,
            itemCount = sheet.comments.size,
        )

        scope.launch {
            try {
                val savedComment = if (editingCommentId == null) {
                    commentRepository.createComment(
                        space = commentSpace,
                        sentenceId = sheet.sentenceId,
                        content = content,
                        questionTargetAiParticipantId = submission.questionTargetAiParticipantId,
                    )
                } else {
                    commentRepository.updateComment(editingCommentId, content)
                }.toUiModel()

                val updated = updateSheet(
                    sentenceId = sheet.sentenceId,
                    isWaiting = { currentSheet -> sheetVersion == requestSheetVersion && currentSheet.isSubmitting },
                ) { currentSheet ->
                    currentSheet.withCommentSaved(
                        savedComment = savedComment,
                        editedCommentId = editingCommentId,
                    )
                }
                val commentCount = updated?.comments?.size
                    ?: (sheet.comments.size + if (editingCommentId == null) 1 else 0)
                onCommentCountChanged(sheet.sentenceId, commentCount)
                track(
                    operation = CrashOperation.COMMENT_SAVE_SUCCEEDED,
                    sentenceId = sheet.sentenceId,
                    itemCount = commentCount,
                )
                if (updated != null) {
                    didSubmitInSheet = true
                    if (editingCommentId == null) composeStarts.clear()
                    val group = commentSpace as? CommentSpace.Group
                    if (group != null &&
                        submission.questionTargetAiParticipantId != null &&
                        savedComment.aiReplyStatus == AiReplyStatus.PENDING &&
                        !leavingReader &&
                        !(updated.openedInPanel && panelClosed)
                    ) {
                        aiReplyRequests.start(group.groupId, sheet.sentenceId, savedComment.commentId)
                    }
                }
                analytics.submitted(
                    sentenceId = sheet.sentenceId,
                    passageSequence = sheet.targetPassageSequence,
                    source = sheet.source,
                    isEditing = editingCommentId != null,
                    commentLength = content.length,
                    result = EventResult.SUCCESS,
                    presentation = presentation,
                    readingSessionId = readingSessionId,
                )
                if (updated?.openedInPanel == true) {
                    dismiss()
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(
                    exception = exception,
                    operation = CrashOperation.COMMENT_SAVE_FAILED,
                    sentenceId = sheet.sentenceId,
                )
                analytics.submitted(
                    sentenceId = sheet.sentenceId,
                    passageSequence = sheet.targetPassageSequence,
                    source = sheet.source,
                    isEditing = editingCommentId != null,
                    commentLength = content.length,
                    result = EventResult.FAILURE,
                    presentation = presentation,
                    readingSessionId = readingSessionId,
                )
                val unavailableAiId = submission.questionTargetAiParticipantId
                    .takeIf { (exception as? ApiException)?.code == "AI_PARTICIPANT_NOT_FOUND" }
                val error = if (unavailableAiId != null) {
                    activeAiParticipants = activeAiParticipants.filterNot { it.aiParticipantId == unavailableAiId }
                    ApiErrorUi("선택한 AI가 모임에 참여하고 있지 않아요.", ApiRecovery.EDIT_INPUT)
                } else {
                    exception.apiError(
                        "댓글을 저장하지 못했어요. 다시 시도해 주세요.",
                        checkCreationResult = editingCommentId == null,
                        inputRequest = true,
                    )
                }
                updateSheet(
                    sentenceId = sheet.sentenceId,
                    isWaiting = { currentSheet -> sheetVersion == requestSheetVersion && currentSheet.isSubmitting },
                ) { currentSheet ->
                    currentSheet.copy(
                        submission = CommentSubmissionState.Failed.from(error, submission),
                        aiParticipants = activeAiParticipants,
                        questionTargetAiParticipantId =
                            availableAiParticipantId(currentSheet.questionTargetAiParticipantId),
                    )
                }
            } finally {
                refreshAfterMutation(sheet.sentenceId)
            }
        }
    }

    fun retryAiQuestion(sentenceId: Long, questionId: Long) {
        val group = commentSpace as? CommentSpace.Group ?: return
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId }
        if (leavingReader || sheet?.editingCommentId == questionId || sheet?.deletingCommentId == questionId) return
        val inPanel = sheet?.openedInPanel ?: true
        if (inPanel && panelClosed) return
        val comments = sheet?.comments ?: panelCommentsFor(sentenceId) ?: return
        val question = comments.firstOrNull { it.commentId == questionId } ?: return
        if (!aiQuestionRetryUiState.canRetry(question)) return
        val requestSheetVersion = sheetVersion
        val requestPanelCloseVersion = panelCloseVersion

        aiQuestionRetry.start(
            group = group,
            sentenceId = sentenceId,
            question = question,
            thread = comments,
            onRegistered = { replacement, newlyRegistered ->
                replaceAiQuestion(sentenceId, questionId, replacement, comments)
                val isStillVisible = if (inPanel) {
                    !panelClosed
                } else {
                    uiState?.sentenceId == sentenceId && sheetVersion == requestSheetVersion
                }
                if (newlyRegistered &&
                    isStillVisible &&
                    panelCloseVersion == requestPanelCloseVersion &&
                    !leavingReader &&
                    replacement.aiReplyStatus == AiReplyStatus.PENDING
                ) {
                    aiReplyRequests.start(group.groupId, sentenceId, replacement.commentId)
                }
            },
            onParticipantMissing = { target ->
                setAiParticipants(activeAiParticipants.filterNot { it.aiParticipantId == target })
            },
        )
    }

    internal fun visibleCommentsAfterAiRetry(sentenceId: Long, comments: List<CommentUiModel>): List<CommentUiModel> =
        aiQuestionRetry.onCommentsLoaded(sentenceId, comments)

    private fun replaceAiQuestion(
        sentenceId: Long,
        questionId: Long,
        replacement: CommentUiModel,
        originalThread: List<CommentUiModel>,
    ) {
        val sheet = uiState?.takeIf { it.sentenceId == sentenceId }
        val comments = sheet?.takeUnless { it.isLoading }?.comments ?: panelCommentsFor(sentenceId) ?: originalThread
        val remaining = comments.filterNot { it.commentId == questionId }
        val updated = if (remaining.any { it.commentId == replacement.commentId }) {
            remaining
        } else {
            (remaining + replacement).sortedBy { it.createdAt }
        }
        if (sheet != null) {
            cancelLoad()
            updateSheet(sentenceId, isWaiting = { true }) {
                it.copy(comments = updated, isLoading = false, loadError = null)
            }
        } else {
            onCommentsUpdated(sentenceId, updated)
        }
        if (updated.size != comments.size) onCommentCountChanged(sentenceId, updated.size)
    }

    fun report(commentId: Long) {
        val sheet = uiState ?: return
        if (sheet.reportState is ReportState.Loading) return

        uiState = sheet.copy(reportState = ReportState.Loading)

        scope.launch {
            try {
                commentRepository.reportComment(commentId)
                analytics.reported(commentId = commentId, result = EventResult.SUCCESS)
                updateSheet(
                    sentenceId = sheet.sentenceId,
                    isWaiting = { currentSheet -> currentSheet.reportState is ReportState.Loading },
                ) { currentSheet ->
                    currentSheet.copy(reportState = ReportState.Success)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                recordFailure(
                    exception = exception,
                    operation = CrashOperation.COMMENT_REPORT_FAILED,
                    sentenceId = sheet.sentenceId,
                )
                analytics.reported(commentId = commentId, result = EventResult.FAILURE)
                updateSheet(
                    sentenceId = sheet.sentenceId,
                    isWaiting = { currentSheet -> currentSheet.reportState is ReportState.Loading },
                ) { currentSheet ->
                    currentSheet.copy(
                        reportState = ReportState.Failure(exception.apiError("댓글을 신고하지 못했어요.").message),
                    )
                }
            }
        }
    }

    fun consumeReportResult() {
        val sheet = uiState ?: return
        if (sheet.reportState is ReportState.Loading) return

        uiState = sheet.copy(reportState = ReportState.Idle)
    }

    fun toggleLike(commentId: Long) {
        val curSheetVersion = sheetVersion
        val sheet = uiState ?: return
        if (!isCommentLikeEnabled()) return
        val comment = sheet.comments.firstOrNull { it.commentId == commentId } ?: return
        if (comment.isLikePending || isPanelLikePending(commentId) || isLikeRequestPending(commentId)) return

        val liked = !comment.likedByMe
        uiState = sheet.copy(
            comments = sheet.comments.map { current ->
                if (current.commentId == commentId) {
                    current.toggleLikeOptimistically()
                } else {
                    current
                }
            },
            likeErrorMessage = null,
        )

        scope.launch {
            if (!isCommentLikeEnabled()) {
                restoreLike(comment, sheet.sentenceId, curSheetVersion)
                return@launch
            }
            val result = submitLike(sheet.sentenceId, commentId, liked, sheet.source)
            if (result == null) {
                restoreLike(comment, sheet.sentenceId, curSheetVersion, COMMENT_LIKE_ERROR_MESSAGE)
                return@launch
            }
            val updated = comment.copy(
                likeCount = result.likeCount,
                likedByMe = result.likedByMe,
                isLikePending = false,
            )
            onLikeUpdated(sheet.sentenceId, updated)
            if (curSheetVersion != sheetVersion) return@launch

            updateSheet(
                sentenceId = sheet.sentenceId,
                isWaiting = { currentSheet ->
                    currentSheet.comments.any { it.commentId == commentId && it.isLikePending }
                },
            ) { currentSheet ->
                currentSheet.copy(
                    comments = currentSheet.comments.map { current ->
                        if (current.commentId == commentId) current.withLikeFrom(updated) else current
                    },
                )
            }
        }
    }

    fun isLikeRequestPending(commentId: Long): Boolean = commentId in likeRequests

    suspend fun submitLike(
        sentenceId: Long,
        commentId: Long,
        liked: Boolean,
        source: CommentSheetSource,
    ): CommentLikeModel? {
        if (!likeRequests.add(commentId)) return null
        return try {
            commentRepository.setCommentLiked(commentId, liked).also {
                analytics.likeSubmitted(commentId, sentenceId, liked, EventResult.SUCCESS, source)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            analytics.likeSubmitted(commentId, sentenceId, liked, EventResult.FAILURE, source)
            recordFailure(
                exception = exception,
                operation = CrashOperation.COMMENT_LIKE_FAILED,
                sentenceId = sentenceId,
            )
            null
        } finally {
            likeRequests.remove(commentId)
        }
    }

    fun applyPanelLike(sentenceId: Long, comment: CommentUiModel) {
        if (uiState?.sentenceId != sentenceId) return
        updateSheet(
            sentenceId = sentenceId,
            isWaiting = { sheet -> sheet.comments.any { it.commentId == comment.commentId } },
        ) { sheet ->
            sheet.copy(
                comments = sheet.comments.map { current ->
                    if (current.commentId == comment.commentId) current.withLikeFrom(comment) else current
                },
            )
        }
        if (loadJob?.isActive == true) refresh(sentenceId)
    }

    private fun restoreLike(
        comment: CommentUiModel,
        sentenceId: Long,
        requestSheetVersion: Long,
        errorMessage: String? = null,
    ) {
        if (requestSheetVersion != sheetVersion) return

        updateSheet(
            sentenceId = sentenceId,
            isWaiting = { sheet ->
                sheet.comments.any { it.commentId == comment.commentId && it.isLikePending }
            },
        ) { sheet ->
            sheet.copy(
                comments = sheet.comments.map { current ->
                    if (current.commentId == comment.commentId) {
                        current.copy(
                            likeCount = comment.likeCount,
                            likedByMe = comment.likedByMe,
                            isLikePending = false,
                        )
                    } else {
                        current
                    }
                },
                likeErrorMessage = errorMessage,
            )
        }
    }

    fun consumeLikeError() {
        val sheet = uiState ?: return
        uiState = sheet.copy(likeErrorMessage = null)
    }

    private fun updateSheet(
        sentenceId: Long,
        isWaiting: (CommentSheetUiState) -> Boolean,
        transform: (CommentSheetUiState) -> CommentSheetUiState,
    ): CommentSheetUiState? {
        val sheet = uiState
            ?.takeIf { currentSheet -> currentSheet.sentenceId == sentenceId && isWaiting(currentSheet) }
            ?: return null
        val updated = transform(sheet)
        uiState = updated
        if (
            !updated.isLoading &&
            updated.loadError == null &&
            (sheet.isLoading || updated.comments != sheet.comments)
        ) {
            onCommentsUpdated(sentenceId, updated.comments)
        }
        persistDraft()
        return updated
    }

    private fun persistDraft() {
        val sheet = uiState?.takeUnless { it.isPanelDeleteOnly } ?: return
        savedStateHandle[SHEET_INPUT_KEY] = sheet.input
        savedStateHandle[SHEET_AI_TARGET_KEY] = sheet.questionTargetAiParticipantId
        submissionSavedState.save(sheet.submission)
        if (sheet.editingCommentId == null) {
            savedStateHandle.remove<Long>(SHEET_EDITING_COMMENT_ID_KEY)
        } else {
            savedStateHandle[SHEET_EDITING_COMMENT_ID_KEY] = sheet.editingCommentId
        }
    }

    private fun availableAiParticipantId(aiParticipantId: Long?): Long? =
        aiParticipantId?.takeIf { id -> activeAiParticipants.any { it.aiParticipantId == id } }

    private fun applyAiReplyResult(sentenceId: Long, questionId: Long, result: AiReplyLookupResult) {
        val sheet = uiState?.takeIf { current ->
            current.sentenceId == sentenceId && current.comments.any { it.commentId == questionId }
        }
        if (sheet == null) {
            onAiReplyOutsideSheet(sentenceId, questionId, result)?.let { onCommentCountChanged(sentenceId, it) }
            return
        }
        val comments = sheet.comments.withAiReplyResult(questionId, result)
        if (comments == sheet.comments) return
        cancelLoad()
        updateSheet(sentenceId, isWaiting = { true }) {
            it.copy(comments = comments, isLoading = false, loadError = null)
        }
        if (comments.size != sheet.comments.size) onCommentCountChanged(sentenceId, comments.size)
    }

    private fun cancelLoad() {
        loadJob?.cancel()
        loadJob = null
    }

    private fun prepareMutation() {
        if (loadJob?.isActive == true) {
            refreshPending = true
            cancelLoad()
        }
    }

    private fun refreshAfterMutation(sentenceId: Long) {
        if (!refreshPending) return
        refreshPending = false
        refresh(sentenceId)
    }

    private fun track(
        operation: CrashOperation,
        sentenceId: Long,
        itemCount: Int? = null,
    ) {
        crashReporter.track(
            level = CrashLogLevel.INFO,
            context = crashContext(operation, sentenceId, itemCount),
        )
    }

    private fun recordFailure(
        exception: Exception,
        operation: CrashOperation,
        sentenceId: Long,
    ) {
        crashReporter.recordException(
            throwable = exception,
            context = crashContext(operation, sentenceId, null),
        )
    }

    private companion object {
        const val SHEET_SENTENCE_ID_KEY = "commentSheetSentenceId"
        const val SHEET_SOURCE_KEY = "commentSheetSource"
        const val SHEET_OPENED_IN_PANEL_KEY = "commentSheetOpenedInPanel"
        const val SHEET_COLLECTION_VISIT_KEY = "commentSheetCollectionVisitId"
        const val SHEET_COLLECTION_FILTER_KEY = "commentSheetCollectionFilter"
        const val SHEET_UNREAD_COUNT_KEY = "commentSheetUnreadCountAtOpen"
        const val SHEET_COMMENTS_SHOWN_KEY = "commentSheetCommentsShown"
        const val SHEET_PASSAGE_SEQUENCE_KEY = "commentSheetPassageSequence"
        const val SHEET_TARGET_PASSAGE_SEQUENCE_KEY = "commentSheetTargetPassageSequence"
        const val SHEET_INPUT_KEY = "commentSheetInput"
        const val SHEET_AI_TARGET_KEY = "commentSheetAiParticipantId"
        const val SHEET_EDITING_COMMENT_ID_KEY = "commentSheetEditingCommentId"
        const val SHEET_SCROLL_TO_LATEST_KEY = "commentSheetScrollToLatest"
    }
}

// 모아보기에서 연 시트만 본문 이동 위치를 갖는다.
private fun sheetSourceOf(targetPassageSequence: Int?): CommentSheetSource =
    if (targetPassageSequence == null) CommentSheetSource.READER else CommentSheetSource.COMMENT_COLLECTION

private fun CommentSheetUiState.findMyComment(commentId: Long): CommentUiModel? =
    comments.firstOrNull { comment -> comment.commentId == commentId && comment.isMine }

private fun CommentSheetUiState.withCommentDeleted(commentId: Long): CommentSheetUiState {
    val wasEditingDeletedComment = editingCommentId == commentId

    return copy(
        comments = comments.filterNot { comment -> comment.commentId == commentId },
        input = if (wasEditingDeletedComment) "" else input,
        editingCommentId = if (wasEditingDeletedComment) null else editingCommentId,
        deletingCommentId = null,
        isDeleting = false,
        submission = submission.afterInputChanged(),
        deleteErrorMessage = null,
    )
}

internal fun CommentSheetUiState.withCommentSaved(
    savedComment: CommentUiModel,
    editedCommentId: Long?,
): CommentSheetUiState = copy(
    comments = if (editedCommentId == null) {
        comments + savedComment
    } else {
        comments.map { comment ->
            if (comment.commentId == editedCommentId) {
                comment.copy(
                    nickname = savedComment.nickname,
                    content = savedComment.content,
                    updatedAt = savedComment.updatedAt,
                )
            } else {
                comment
            }
        }
    },
    input = "",
    editingCommentId = null,
    submission = CommentSubmissionState.Idle,
)
