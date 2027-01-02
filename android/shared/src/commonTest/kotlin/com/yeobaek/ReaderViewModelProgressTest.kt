package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.analytics.ReaderSessionEnd
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.core.notification.AppNotifications
import com.yeobaek.core.readingprogress.ReadingProgress
import com.yeobaek.core.readingprogress.ReadingProgressKey
import com.yeobaek.core.readingprogress.ReadingProgressStore
import com.yeobaek.core.readingprogress.ReadingProgressSyncCoordinator
import com.yeobaek.core.readingprogress.ReadingSpace
import com.yeobaek.data.api.createCommentApi
import com.yeobaek.data.api.createReaderApi
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.data.repository.ReaderRepository
import com.yeobaek.data.repositoryImpl.remote.CommentRepositoryImpl
import com.yeobaek.data.repositoryImpl.remote.ReaderRepositoryImpl
import com.yeobaek.feature.reader.ReaderCommentTarget
import com.yeobaek.feature.reader.ReaderLoadState
import com.yeobaek.feature.reader.ReaderProgressPersistence
import com.yeobaek.feature.reader.ReaderTarget
import com.yeobaek.feature.reader.ReaderViewModel
import com.yeobaek.reader.ReaderTestRepositories
import com.yeobaek.reader.ReaderTestSettings
import com.yeobaek.reader.UnusedPublicRoomRepository
import io.ktor.http.HttpMethod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelProgressTest {
    @Test
    fun automaticCommentPublishedIntoACachedPassageUpdatesTheBodyAndBothCollectionTabs() = runTest {
        var visibleCommentCount = 0
        var unreadCommentCount = 0
        val passageRanges = mutableListOf<Pair<Int, Int>>()
        val countPassageIds = mutableListOf<Long>()
        val collectionFilters = mutableListOf<String>()
        withAiPersonaMockApi({ request ->
            assertEquals(HttpMethod.Get, request.method)
            val query = request.url.parameters
            when (val path = request.url.encodedPath) {
                "/api/v2/clubs/2/passages" -> {
                    val fromSequence = requireNotNull(query["from"]).toInt()
                    val toSequence = requireNotNull(query["to"]).toInt()
                    passageRanges += fromSequence to toSequence
                    val passages = (fromSequence..toSequence).joinToString(",") { sequence ->
                        val count = if (sequence == 3) visibleCommentCount else 0
                        """{"passageId":$sequence,"sequence":$sequence,"chapterId":1,
                            "sentences":[{"sentenceId":$sequence,"sequence":1,"content":"본문 $sequence",
                            "commentCount":$count}]}"""
                    }
                    respondJson("""{"passages":[$passages]}""")
                }

                "/api/v2/clubs/2/comments/new-count" -> {
                    val passageId = requireNotNull(query["currentPassageId"]).toLong()
                    countPassageIds += passageId
                    val count = if (passageId >= 3) unreadCommentCount else 0
                    respondJson("""{"newCommentCount":$count}""")
                }

                "/api/v3/clubs/2/commented-sentences" -> {
                    val filter = requireNotNull(query["filter"])
                    assertEquals("3", query["currentPassageId"])
                    collectionFilters += filter
                    respondJson(
                        """{"commentedSentences":[{"sentenceId":3,"sentenceSequence":1,"passageId":3,
                        "passageSequence":3,"content":"본문 3","commentCount":$visibleCommentCount,
                        "unreadCommentCount":$unreadCommentCount,
                        "future":false,"contentVisibility":"VISIBLE","latestCommentCreatedAt":"2026-12-18T09:03:00"}]}""",
                    )
                }

                else -> error("Unexpected path: $path")
            }
        }) { ktorfit ->
            withReader(
                readerRepository = ReaderRepositoryImpl(ktorfit.createReaderApi()),
                commentRepository = CommentRepositoryImpl(ktorfit.createCommentApi()),
            ) { vm, _, _ ->
                vm.onScreenStarted()
                assertEquals(0, vm.uiState.passages.findSentence(3)?.commentCount)
                assertFalse(vm.uiState.isNewComment)
                visibleCommentCount = 2
                unreadCommentCount = 1
                vm.updateReadingPassage(checkNotNull(vm.uiState.passages.findBySequence(2)))
                vm.updateReadingPassage(checkNotNull(vm.uiState.passages.findBySequence(3)))
                advanceTimeBy(1_000)
                runCurrent()

                assertEquals(2, vm.uiState.passages.findSentence(3)?.commentCount)
                assertEquals(1, vm.uiState.newCommentCount)
                assertEquals(3 to 3, passageRanges.last())
                assertEquals(2, passageRanges.size)
                assertEquals(listOf(1L, 3L), countPassageIds)

                vm.openCommentCollections()
                runCurrent()
                assertEquals(2, vm.uiState.commentedSentences.sentences.single().commentCount)
                vm.selectCommentCollectionFilter(CommentedSentenceFilter.NEW)
                runCurrent()
                val unread = vm.uiState.commentedSentences.sentences.single()
                assertEquals(3L, unread.sentenceId)
                assertEquals(1, unread.unreadCommentCount)
                assertEquals(listOf("ALL", "NEW"), collectionFilters)

                vm.onScreenStopped()
                visibleCommentCount = 3
                unreadCommentCount = 2
                vm.onScreenStarted()
                runCurrent()

                assertEquals(3, vm.uiState.passages.findSentence(3)?.commentCount)
                assertEquals(2, vm.uiState.newCommentCount)
                assertEquals(2, vm.uiState.commentedSentences.sentences.single().unreadCommentCount)
                assertEquals(listOf("ALL", "NEW", "NEW"), collectionFilters)
            }
        }
    }

    @Test
    fun backgroundKeepsTheFirstAiReplyRequestButExplicitReaderExitCancelsIt() = runTest {
        var requestCancelled = false
        withReader(
            configureRepositories = {
                aiParticipants = listOf(AiParticipantModel(12, "셜록 홈즈", null))
                createdComment = CommentModel(
                    32, 7, "독자", "질문", "2026-12-18T09:01:00", null, true,
                    questionTargetAiParticipantId = 12,
                    aiReplyStatus = AiReplyStatus.PENDING,
                )
                replyResult = {
                    try {
                        awaitCancellation()
                    } finally {
                        requestCancelled = true
                    }
                }
            },
        ) { vm, _, _ ->
            vm.onScreenStarted()
            vm.openSentenceComments(vm.uiState.passages.items.first().sentences.first())
            runCurrent()
            vm.commentSheet.selectAiQuestionTarget(12)
            vm.commentSheet.updateInput("질문")
            vm.commentSheet.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()
            assertEquals(setOf(32L), vm.commentSheet.waitingAiQuestionIds)

            vm.onScreenStopped()
            runCurrent()
            assertFalse(requestCancelled)
            assertEquals(setOf(32L), vm.commentSheet.waitingAiQuestionIds)

            vm.exitReader {}
            runCurrent()
            assertTrue(requestCancelled)
            assertTrue(vm.commentSheet.waitingAiQuestionIds.isEmpty())
        }
    }

    @Test
    fun usesTheAiParticipantsFromReaderEntryWhenOpeningSentenceComments() = runTest {
        val holmes = AiParticipantModel(12, "셜록 홈즈", null)
        lateinit var repositories: ReaderTestRepositories
        withReader(
            configureRepositories = {
                aiParticipants = listOf(holmes)
                repositories = this
            },
        ) { vm, _, _ ->
            val firstSentence = vm.uiState.passages.items.first().sentences.first()
            vm.openSentenceComments(firstSentence)
            runCurrent()
            vm.commentSheet.selectAiQuestionTarget(12)

            val sheet = assertNotNull(vm.commentSheet.uiState)
            assertEquals(listOf(holmes), sheet.aiParticipants)
            assertEquals(12L, sheet.questionTargetAiParticipantId)
            assertEquals(1, repositories.detailCalls)
        }
    }

    @Test
    fun snapshotReadFailureIsReportedAndReaderOpensAtServerPosition() = runTest {
        val failure = IllegalStateException("entry snapshot unavailable")
        withReader(
            pendingSequence = 17,
            configureStore = { beforeSnapshot = { throw failure } },
            verifyInitialization = false,
        ) { vm, store, sink ->
            assertIs<ReaderLoadState.Success>(vm.uiState.loadState)
            assertEquals(1, vm.uiState.readingSequence)
            assertTrue(vm.uiState.passages.items.isNotEmpty())
            assertEquals(17, store.get(KEY)?.passageSequence)
            assertSame(failure, sink.errors.single())
            assertTrue(sink.logs.any { it.contains("operation=reader_progress_restore_failed") })
            assertFalse(sink.logs.any { it.contains("operation=reader_load_failed") })

            vm.onInitialPositionApplied(1)
            assertTrue(sink.logs.any { it.contains("resume_source=saved_progress") })
        }
    }

    @Test
    fun resumeReadFailureIsReportedAndReaderOpensAtServerPosition() = runTest {
        val failure = IllegalStateException("local progress unavailable")
        withReader(
            pendingSequence = 17,
            configureStore = { beforeGet = { throw failure } },
            verifyInitialization = false,
        ) { vm, _, sink ->
            assertIs<ReaderLoadState.Success>(vm.uiState.loadState)
            assertEquals(1, vm.uiState.readingSequence)
            assertTrue(vm.uiState.passages.items.isNotEmpty())
            assertSame(failure, sink.errors.single())
            assertTrue(sink.logs.any { it.contains("operation=reader_progress_restore_failed") })
            assertFalse(sink.logs.any { it.contains("operation=reader_load_failed") })

            vm.onInitialPositionApplied(1)
            assertTrue(sink.logs.any { it.contains("resume_source=saved_progress") })
        }
    }

    @Test
    fun cancellationDuringSnapshotReadCancelsReaderLoadWithoutReportingFailure() = runTest {
        var loadJob: Job? = null
        withReader(
            configureStore = {
                beforeSnapshot = {
                    loadJob = currentCoroutineContext()[Job]
                    throw CancellationException("reader cancelled during snapshot")
                }
            },
            verifyInitialization = false,
        ) { vm, _, sink ->
            assertTrue(assertNotNull(loadJob).isCancelled)
            assertIs<ReaderLoadState.Loading>(vm.uiState.loadState)
            assertTrue(sink.errors.isEmpty())
            assertFalse(sink.logs.any { it.contains("operation=reader_loaded ") })
        }
    }

    @Test
    fun cancellationDuringResumeReadCancelsReaderLoadWithoutReportingFailure() = runTest {
        var loadJob: Job? = null
        withReader(
            configureStore = {
                beforeSnapshot = { loadJob = currentCoroutineContext()[Job] }
                beforeGet = { throw CancellationException("reader cancelled during restore") }
            },
            verifyInitialization = false,
        ) { vm, _, sink ->
            assertTrue(assertNotNull(loadJob).isCancelled)
            assertIs<ReaderLoadState.Loading>(vm.uiState.loadState)
            assertTrue(sink.errors.isEmpty())
            assertFalse(sink.logs.any { it.contains("operation=reader_loaded ") })
        }
    }

    @Test
    fun backWhileBackgroundCheckpointIsPendingStillNavigatesAfterLocalCommit() = runTest {
        withReader { vm, store, _ ->
            vm.onInitialPositionApplied(1)
            vm.updateReadingPassage(requireNotNull(vm.uiState.passages.findBySequence(17)))
            runCurrent()
            val gate = CompletableDeferred<Unit>()
            store.beforeCheckpoint = { gate.await() }
            vm.saveReadingProgress(ReaderSessionEnd.BACKGROUND)
            runCurrent()
            var backCount = 0
            vm.saveReadingProgress(ReaderSessionEnd.BACK) { backCount++ }
            vm.saveReadingProgress(ReaderSessionEnd.BACK) { backCount++ }
            runCurrent()
            assertEquals(0, backCount)

            gate.complete(Unit)
            runCurrent()

            assertEquals(1, backCount)
            assertEquals(17, store.get(KEY)?.passageSequence)
            assertNull(vm.progressSaveError)
        }
    }

    @Test
    fun backWaitsForPassageChangesWhileLocalCheckpointIsPending() = runTest {
        withReader { vm, store, _ ->
            vm.onInitialPositionApplied(1)
            vm.updateReadingPassage(requireNotNull(vm.uiState.passages.findBySequence(17)))
            runCurrent()

            val backGate = CompletableDeferred<Unit>()
            store.beforeCheckpoint = { backGate.await() }
            var navigated = false
            vm.saveReadingProgress(ReaderSessionEnd.BACK) { navigated = true }
            runCurrent()

            val scrollGate = CompletableDeferred<Unit>()
            store.beforeCheckpoint = { scrollGate.await() }
            vm.updateReadingPassage(requireNotNull(vm.uiState.passages.findBySequence(18)))
            backGate.complete(Unit)
            runCurrent()

            assertEquals(18, vm.uiState.readingSequence)
            assertEquals(17, store.get(KEY)?.passageSequence)
            assertFalse(navigated)

            scrollGate.complete(Unit)
            runCurrent()

            assertTrue(navigated)
            assertEquals(18, store.get(KEY)?.passageSequence)
        }
    }

    @Test
    fun localWriteFailureBlocksBackAndAllowsRetryWithFeedback() = runTest {
        withReader { vm, store, _ ->
            vm.onInitialPositionApplied(1)
            store.beforeCheckpoint = { error("disk write failed") }
            vm.updateReadingPassage(requireNotNull(vm.uiState.passages.findBySequence(17)))
            var navigated = false
            vm.saveReadingProgress(ReaderSessionEnd.BACK) { navigated = true }
            runCurrent()

            assertFalse(navigated)
            assertNotNull(vm.progressSaveError)
            assertNull(store.get(KEY))

            store.beforeCheckpoint = {}
            vm.saveReadingProgress(ReaderSessionEnd.BACK) { navigated = true }
            runCurrent()

            assertTrue(navigated)
            assertNull(vm.progressSaveError)
            assertEquals(17, store.get(KEY)?.passageSequence)
        }
    }

    @Test
    fun notificationEntryAndPassiveExitDoNotOverwritePendingReadingPosition() = runTest {
        withReader(pendingSequence = 17, notification = ReaderCommentTarget(48, 48)) { vm, store, _ ->
            assertEquals(48, vm.uiState.readingSequence)
            vm.onInitialPositionApplied(48)
            vm.updateReadingPassage(requireNotNull(vm.uiState.passages.findBySequence(48)))
            vm.saveReadingProgress(ReaderSessionEnd.BACKGROUND)
            var navigated = false
            vm.saveReadingProgress(ReaderSessionEnd.BACK) { navigated = true }
            runCurrent()

            assertTrue(navigated)
            assertEquals(17, store.get(KEY)?.passageSequence)
            assertEquals(0, store.checkpointCalls)
        }
    }

    @Test
    fun pendingLocalPositionWinsOverServerAndActualRestoreIsLogged() = runTest {
        withReader(pendingSequence = 17) { vm, store, sink ->
            assertEquals(17, vm.uiState.readingSequence)
            vm.onInitialPositionApplied(17)

            assertEquals(17, store.get(KEY)?.passageSequence)
            val restored = sink.logs.single { it.contains("operation=reader_progress_restored") }
            assertTrue(restored.contains("resume_source=local_pending"))
            assertTrue(restored.contains("expected_passage_sequence=17 initial_passage_sequence=17"))
            assertTrue(restored.startsWith("level=INFO"))
        }
    }

    @Test
    fun mismatchedInitialPositionIsLoggedWithoutOverwritingPendingCheckpoint() = runTest {
        withReader(pendingSequence = 17) { vm, store, sink ->
            vm.onInitialPositionApplied(1)
            runCurrent()

            assertEquals(17, store.get(KEY)?.passageSequence)
            val restored = sink.logs.single { it.contains("operation=reader_progress_restored") }
            assertTrue(restored.startsWith("level=WARN"))
            assertTrue(restored.contains("expected_passage_sequence=17 initial_passage_sequence=1"))
            assertEquals(0, store.checkpointCalls)
        }
    }

    @Test
    fun initialLoadRetryRestoresLocalPositionAndIgnoresRepeatedClicks() = runTest {
        var attempts = 0
        withReader(
            pendingSequence = 17,
            verifyInitialization = false,
            configureRepositories = {
                beforePassages = { _, _ ->
                    attempts++
                    if (attempts == 1) throw ApiException(ApiFailureKind.CONNECTION)
                }
            },
        ) { vm, _, _ ->
            assertIs<ReaderLoadState.Failed>(vm.uiState.loadState)
            vm.retryReader()
            vm.retryReader()
            runCurrent()
            assertIs<ReaderLoadState.Success>(vm.uiState.loadState)
            assertEquals(17, vm.uiState.readingSequence)
            assertEquals(2, attempts)
        }
    }

    @Test
    fun paginationFailureKeepsBodyAndWaitsForExplicitRetry() = runTest {
        var fail = false
        var requests = 0
        withReader(configureRepositories = {
            passageCount = 300
            beforePassages = { _, _ ->
                requests++
                if (fail) throw ApiException(ApiFailureKind.TIMEOUT)
            }
        }) { vm, _, _ ->
            val body = vm.uiState.passages
            val position = vm.uiState.readingSequence
            fail = true
            vm.loadNextPassages()
            runCurrent()
            assertNotNull(vm.uiState.passageError)
            assertSame(body, vm.uiState.passages)
            assertEquals(position, vm.uiState.readingSequence)
            vm.loadNextPassages()
            runCurrent()
            assertEquals(2, requests)
            fail = false
            vm.retryPassageLoad()
            vm.retryPassageLoad()
            runCurrent()
            assertEquals(3, requests)
            assertNull(vm.uiState.passageError)
            assertTrue(vm.uiState.passages.items.size > body.items.size)
            assertEquals(position, vm.uiState.readingSequence)
        }
    }

    private suspend fun TestScope.withReader(
        pendingSequence: Int? = null,
        notification: ReaderCommentTarget? = null,
        configureStore: TestProgressStore.() -> Unit = {},
        configureRepositories: ReaderTestRepositories.() -> Unit = {},
        verifyInitialization: Boolean = true,
        readerRepository: ReaderRepository? = null,
        commentRepository: CommentRepository? = null,
        block: suspend (ReaderViewModel, TestProgressStore, RecordingCrashSink) -> Unit,
    ) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModels = ViewModelStore()
        try {
            val store = TestProgressStore()
            if (pendingSequence != null) store.checkpoint(KEY, pendingSequence.toLong(), pendingSequence)
            store.checkpointCalls = 0
            store.configureStore()
            val coordinator = ReadingProgressSyncCoordinator(
                memberId = MutableStateFlow(7),
                store = store,
                sender = { CompletableDeferred<Int>().await() },
                scope = backgroundScope,
            )
            val repositories = ReaderTestRepositories().apply(configureRepositories)
            val sink = RecordingCrashSink()
            val vm = ReaderViewModel(
                savedStateHandle = SavedStateHandle(),
                readerTarget = ReaderTarget.Group(2),
                bookRepository = repositories,
                groupRepository = repositories,
                publicRoomRepository = UnusedPublicRoomRepository,
                readerRepository = readerRepository ?: repositories,
                readerPreferences = ReaderPreferences(ReaderTestSettings()),
                commentRepository = commentRepository ?: repositories,
                crashReporter = CrashReporter(isDebug = false, sink = sink),
                analyticsTracker = AnalyticsTracker(NoOpAnalyticsClient, emptyMap()),
                notifications = AppNotifications(),
                isCommentLikeEnabled = { false },
                progressPersistence = ReaderProgressPersistence(7, ReaderTarget.Group(2), store, coordinator),
                commentTarget = notification,
            )
            viewModels.put("reader", vm)
            runCurrent()
            if (verifyInitialization) {
                assertIs<ReaderLoadState.Success>(vm.uiState.loadState)
                assertTrue(sink.errors.isEmpty(), "Reader initialization must succeed")
            }
            block(vm, store, sink)
        } finally {
            viewModels.clear()
            Dispatchers.resetMain()
        }
    }

    private class RecordingCrashSink : CrashSink {
        val logs = mutableListOf<String>()
        val errors = mutableListOf<Throwable>()
        override fun log(message: String) {
            logs.add(message)
        }
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable) {
            errors.add(throwable)
        }
    }

    private class TestProgressStore : ReadingProgressStore {
        private val values = mutableMapOf<ReadingProgressKey, ReadingProgress>()
        var beforeCheckpoint: suspend () -> Unit = {}
        var beforeSnapshot: suspend () -> Unit = {}
        var beforeGet: suspend () -> Unit = {}
        var checkpointCalls = 0
        override suspend fun checkpoint(
            key: ReadingProgressKey,
            passageId: Long,
            passageSequence: Int,
        ): ReadingProgress {
            checkpointCalls++
            beforeCheckpoint()
            val old = values[key]
            if (old?.passageId == passageId) return old
            return ReadingProgress(key, passageId, passageSequence, (old?.revision ?: 0) + 1, old?.syncedRevision ?: 0)
                .also { values[key] = it }
        }

        override suspend fun get(key: ReadingProgressKey): ReadingProgress? {
            beforeGet()
            return values[key]
        }

        override suspend fun snapshot(memberId: Int, space: ReadingSpace, spaceId: Long): List<ReadingProgress> {
            beforeSnapshot()
            return values.values.filter {
                it.key.memberId == memberId && it.key.space == space && it.key.spaceId == spaceId
            }
        }

        override suspend fun pending(memberId: Int): List<ReadingProgress> =
            values.values.filter { it.key.memberId == memberId && it.pending }

        override suspend fun acknowledge(key: ReadingProgressKey, revision: Long) {
            values[key]?.takeIf { it.revision == revision }?.let {
                values[key] = it.copy(syncedRevision = revision)
            }
        }

        override suspend fun removeMember(memberId: Int) {
            values.keys.filter { it.memberId == memberId }.forEach(values::remove)
        }
    }

    private companion object {
        val KEY = ReadingProgressKey(7, ReadingSpace.GROUP, 2, 11)
    }
}
