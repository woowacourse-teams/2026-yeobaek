package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsClient
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.core.notification.AppNotifications
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.core.readingprogress.ReadingProgress
import com.yeobaek.core.readingprogress.ReadingProgressKey
import com.yeobaek.core.readingprogress.ReadingProgressStore
import com.yeobaek.core.readingprogress.ReadingProgressSyncCoordinator
import com.yeobaek.core.readingprogress.ReadingSpace
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.data.model.PassagesModel
import com.yeobaek.data.repository.ReaderRepository
import com.yeobaek.feature.reader.ReaderLoadState
import com.yeobaek.feature.reader.ReaderMode
import com.yeobaek.feature.reader.ReaderProgressPersistence
import com.yeobaek.feature.reader.ReaderTarget
import com.yeobaek.feature.reader.ReaderViewModel
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.reader.ReaderTestRepositories
import com.yeobaek.reader.ReaderTestSettings
import com.yeobaek.reader.UnusedPublicRoomRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ReaderViewModelSettingsTest {
    private val stored = ReaderSettings(
        fontSize = 22,
        lineSpacingPercent = 180,
        paragraphSpacing = 24,
        horizontalMargin = 16,
        theme = ReaderTheme.DARK,
    )

    @Test
    fun openingReaderRestoresAllStoredSettings() = runTest {
        withReader { vm, _, _ ->
            assertEquals(stored, vm.uiState.readerSettings)
        }
    }

    @Test
    fun dismissingSettingsFlushesTheFinalSliderPosition() = runTest {
        withReader { vm, preferences, analytics ->
            vm.toggleTextSettingMenu()
            vm.updateReaderSetting(ReaderSetting.HORIZONTAL_MARGIN, 40)
            vm.updateReaderSetting(ReaderSetting.HORIZONTAL_MARGIN, 48)
            assertEquals(stored.copy(horizontalMargin = 48), vm.uiState.readerSettings)
            assertEquals(stored, preferences.getSettings())

            vm.dismissTextSettingMenu()

            assertFalse(vm.uiState.isTextSettingMenuExpanded)
            assertEquals(stored.copy(horizontalMargin = 48), preferences.getSettings())
            val changed = analytics.single("reader_settings_changed")
            assertEquals("dismiss", changed["trigger"])
            assertEquals(16, changed["from_horizontal_margin"])
            assertEquals(48, changed["horizontal_margin"])
        }
    }

    @Test
    fun stoppingDuringAnAdjustmentPersistsItAndClosesTheSameReadingSessionWithCurrentSettings() = runTest {
        withReader { vm, preferences, analytics ->
            val loaded = analytics.single("reader_loaded")
            val sessionId = assertIs<String>(loaded["reading_session_id"])
            assertTrue(sessionId.isNotBlank())
            val initial = mapOf<String, Any>(
                "font_size" to 22,
                "line_spacing_percent" to 180,
                "paragraph_spacing" to 24,
                "horizontal_margin" to 16,
                "reader_theme" to "dark",
            )
            assertEquals(initial, loaded.filterKeys { it in initial })

            vm.toggleTextSettingMenu()
            vm.updateReaderSetting(ReaderSetting.LINE_SPACING, 220)
            assertEquals(stored, preferences.getSettings())
            vm.onScreenStopped()

            assertEquals(stored.copy(lineSpacingPercent = 220), preferences.getSettings())
            val changed = analytics.single("reader_settings_changed")
            val closed = analytics.single("reader_closed")
            val latest = initial + ("line_spacing_percent" to 220)
            for (event in listOf(changed, closed)) {
                assertEquals(sessionId, event["reading_session_id"])
                assertEquals(latest, event.filterKeys { it in initial })
            }
            assertEquals("background", changed["trigger"])
            assertEquals(listOf("line_spacing_percent"), changed["changed_fields"])
            assertEquals(180, changed["from_line_spacing_percent"])
            assertEquals("background", closed["ended_by"])
        }
    }

    @Test
    fun overlappingChangesPrepareTheSameLiveSettingsThatAreApplied() = runTest {
        withReader { vm, _, _ ->
            val prepared = mutableListOf<Pair<ReaderSettings, ReaderSettings>>()
            val beforeChange: (ReaderSettings) -> Unit = { target ->
                prepared.add(vm.uiState.readerSettings to target)
            }
            vm.updateReaderSetting(ReaderSetting.FONT_SIZE, 26, beforeChange)
            vm.updateReaderSetting(ReaderSetting.LINE_SPACING, 240, beforeChange)

            val largerFont = stored.copy(fontSize = 26)
            val finalSettings = largerFont.copy(lineSpacingPercent = 240)
            assertEquals(listOf(stored to largerFont, largerFont to finalSettings), prepared)
            assertEquals(finalSettings, vm.uiState.readerSettings)
        }
    }

    @Test
    fun fontChoicePersistsImmediatelyAndEmitsOneSessionLinkedChange() = runTest {
        withReader { vm, preferences, analytics ->
            var prepared: ReaderSettings? = null
            vm.selectReaderFont(ReaderFont.BuiltIn.RIDIBATANG) { prepared = it }
            vm.selectReaderFont(ReaderFont.BuiltIn.RIDIBATANG)
            assertEquals(stored.copy(font = ReaderFont.BuiltIn.RIDIBATANG), prepared)
            assertEquals(prepared, preferences.getSettings())
            val event = analytics.single("reader_settings_changed")
            assertEquals("font_selected", event["trigger"])
            assertEquals("ridibatang", event["reader_font"])
            assertEquals(analytics.single("reader_loaded")["reading_session_id"], event["reading_session_id"])
        }
    }

    @Test
    fun fontFallbackPersistsGowunDodumWithoutChangingTheOtherViewerSettings() = runTest {
        withReader { vm, preferences, analytics ->
            vm.selectReaderFont(ReaderFont.Added("a".repeat(64)))
            vm.fallbackReaderFont()
            vm.fallbackReaderFont()
            assertEquals(stored, vm.uiState.readerSettings)
            assertEquals(stored, preferences.getSettings())
            val fallback = analytics.events.filter {
                it.first == "reader_settings_changed" &&
                    it.second["trigger"] == "font_fallback"
            }
            assertEquals(1, fallback.size)
        }
    }

    @Test
    fun settingsFlowSurvivesBackgroundAndNewEventsKeepTheirOwnSessionIdentity() = runTest {
        withReader { vm, _, analytics ->
            vm.toggleTextSettingMenu()
            vm.readerTelemetry.settings.pageShown("font_list")
            val settingsId = analytics.single("text_setting_opened")["settings_session_id"]
            val firstSession = analytics.single("reader_loaded")["reading_session_id"]
            vm.onScreenStopped()
            assertTrue(vm.uiState.isTextSettingMenuExpanded)
            vm.onScreenStarted()
            vm.readerTelemetry.settings.pageShown("font_list")
            vm.dismissTextSettingMenu()
            val loaded = analytics.events.filter { it.first == "reader_loaded" }
            assertEquals(2, loaded.size)
            val nextSession = loaded.last().second["reading_session_id"]
            assertTrue(firstSession != nextSession)
            assertEquals(settingsId, analytics.single("text_setting_closed")["settings_session_id"])
            assertEquals(nextSession, analytics.single("text_setting_closed")["reading_session_id"])
            assertEquals(1, analytics.events.count { it.first == "reader_settings_page_viewed" })
        }
    }

    @Test
    fun fontApplyResultKeepsTheChangeAndSettingsSessionAfterClosingTheDialog() = runTest {
        withReader { vm, _, analytics ->
            vm.toggleTextSettingMenu()
            vm.selectReaderFont(ReaderFont.BuiltIn.RIDIBATANG)
            val change = analytics.single("reader_settings_changed")
            vm.dismissTextSettingMenu()
            vm.readerTelemetry.rendered(vm.uiState.readerSettings, "preserved")
            val applied = analytics.single("reader_settings_apply_result")
            assertEquals(change["settings_change_id"], applied["settings_change_id"])
            assertEquals(change["settings_session_id"], applied["settings_session_id"])
            assertEquals("preserved", applied["position_restore_result"])
            assertEquals("ridibatang", applied["target_reader_font"])
            assertEquals("user", change["font_selection_origin"])
        }
    }

    @Test
    fun repeatedResetRecordsIntentWithoutDuplicatingTheActualChange() = runTest {
        withReader { vm, _, analytics ->
            vm.toggleTextSettingMenu()
            vm.resetReaderSettings()
            vm.resetReaderSettings()
            val reset = analytics.events.filter { it.first == "reader_settings_reset_clicked" }
            assertEquals(listOf(false, true), reset.map { it.second["was_already_default"] })
            assertEquals(1, analytics.events.count { it.first == "reader_settings_changed" })
            assertEquals("reset", analytics.single("reader_settings_changed")["font_selection_origin"])
        }
    }

    @Test
    fun missingChapterTargetRecordsFailureBeforeTheReaderCloses() = runTest {
        val repositories = ReaderTestRepositories()
        val readerRepository = object : ReaderRepository by repositories {
            override suspend fun getPassages(groupId: Long, from: Int, to: Int): PassagesModel {
                val response = repositories.getPassages(groupId, from, to)
                return response.copy(passages = response.passages.filterNot { it.sequence == 90 })
            }
        }
        withReader(readerRepository) { vm, _, analytics ->
            assertFalse(vm.uiState.passages.containsSequence(90))
            val originalPassages = vm.uiState.passages
            val originalSequence = vm.uiState.readingSequence
            vm.selectChapter(ChapterUiModel(2, 100, 2, 90, "다음 장"))
            runCurrent()

            val result = analytics.single("reader_chapter_navigation_result")
            assertEquals("failed", result["result"])
            assertEquals("target_not_found", result["error_code"])
            assertEquals(90, result["target_passage_sequence"])
            assertEquals(analytics.single("chapter_selected")["navigation_id"], result["navigation_id"])
            assertIs<ReaderMode.Idle>(vm.uiState.mode)
            assertEquals(originalPassages, vm.uiState.passages)
            assertEquals(originalSequence, vm.uiState.readingSequence)

            vm.onScreenStopped()
            assertEquals(
                listOf(result),
                analytics.events.filter { it.first == "reader_chapter_navigation_result" }.map { it.second },
            )
        }
    }

    private fun TestScope.withReader(
        readerRepository: ReaderRepository? = null,
        block: (ReaderViewModel, ReaderPreferences, Events) -> Unit,
    ) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val viewModels = ViewModelStore()
        try {
            val settings = ReaderTestSettings()
            val preferences = ReaderPreferences(settings).also { it.saveSettings(stored) }
            val analytics = Events()
            val target = ReaderTarget.Group(2)
            val sync = ReadingProgressSyncCoordinator(
                memberId = MutableStateFlow(null),
                store = UnusedProgressStore,
                sender = { error("Signed-out reader attempted progress sync") },
                scope = backgroundScope,
            )
            val repositories = ReaderTestRepositories()
            val vm = ReaderViewModel(
                savedStateHandle = SavedStateHandle(),
                readerTarget = target,
                bookRepository = repositories,
                groupRepository = repositories,
                publicRoomRepository = UnusedPublicRoomRepository,
                readerRepository = readerRepository ?: repositories,
                readerPreferences = ReaderPreferences(settings),
                commentRepository = repositories,
                crashReporter = CrashReporter(isDebug = false, sink = TestCrashSink),
                analyticsTracker = AnalyticsTracker(analytics),
                notifications = AppNotifications(),
                isCommentLikeEnabled = { false },
                progressPersistence = ReaderProgressPersistence(null, target, UnusedProgressStore, sync),
            )
            viewModels.put("reader", vm)
            vm.onScreenStarted()
            runCurrent()
            assertIs<ReaderLoadState.Success>(vm.uiState.loadState)
            block(vm, preferences, analytics)
        } finally {
            viewModels.clear()
            Dispatchers.resetMain()
        }
    }

    private class Events : AnalyticsClient by NoOpAnalyticsClient {
        val events = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun capture(eventName: String, properties: Map<String, Any>) {
            events.add(eventName to properties)
        }

        fun single(name: String): Map<String, Any> = events.single { it.first == name }.second
    }

    private object TestCrashSink : CrashSink {
        override fun log(message: String) = Unit
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable): Unit = throw throwable
    }

    private object UnusedProgressStore : ReadingProgressStore {
        private fun unexpected(): Nothing = error("Signed-out reader accessed member progress")

        override suspend fun checkpoint(
            key: ReadingProgressKey,
            passageId: Long,
            passageSequence: Int,
        ): ReadingProgress = unexpected()
        override suspend fun get(key: ReadingProgressKey): ReadingProgress? = unexpected()
        override suspend fun snapshot(memberId: Int, space: ReadingSpace, spaceId: Long): List<ReadingProgress> =
            unexpected()
        override suspend fun pending(memberId: Int): List<ReadingProgress> = unexpected()
        override suspend fun acknowledge(key: ReadingProgressKey, revision: Long): Unit = unexpected()
        override suspend fun removeMember(memberId: Int): Unit = unexpected()
    }
}
