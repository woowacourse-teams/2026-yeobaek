package com.yeobaek

import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.analytics.ReaderDetailEvent
import com.yeobaek.core.analytics.ReaderSettingsChangeTrigger
import com.yeobaek.core.analytics.ReaderSettingsChanged
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderFontSelectionOrigin
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.feature.reader.ReaderSurface
import com.yeobaek.feature.reader.ReaderTelemetry
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class ReaderTelemetryTest {
    private class Fixture {
        val clock = TestTimeSource()
        var current = ReaderSettings()
        val events = mutableListOf<ReaderDetailEvent>()
        val telemetry = ReaderTelemetry({ current }, events::add, timeSource = clock)
        fun foreground(id: String = "reading-1") {
            telemetry.foreground(true)
            telemetry.startSession(id)
            telemetry.surface(ReaderSurface(dataState = "success", fontReady = true, layoutReady = true))
        }
        fun event(action: ReaderDetailAction) = events.single { it.action == action }.properties
        fun events(action: ReaderDetailAction) = events.filter { it.action == action }.map { it.properties }
    }

    @Test fun contentsAreCountedOncePerForegroundSessionWithAStableVisit() {
        val f = Fixture()
        f.foreground()
        f.telemetry.rendered(f.current, "not_required")
        f.telemetry.rendered(f.current, "not_required")
        f.telemetry.foreground(false)
        f.clock += 10.seconds
        f.foreground("reading-2")
        f.telemetry.rendered(f.current, "not_required")
        val shown = f.events(ReaderDetailAction.CONTENTS_SHOWN)
        assertEquals(2, shown.size)
        assertEquals(shown.first()["reader_visit_id"], shown.last()["reader_visit_id"])
        assertNotEquals(shown.first()["reading_session_id"], shown.last()["reading_session_id"])
        assertEquals("foreground_resume", shown.last()["show_trigger"])
        assertEquals(0L, shown.last()["loading_duration_ms"])
    }

    @Test fun engagementExcludesSettingsModalCommentsBackgroundAndNativePicker() {
        val f = Fixture()
        f.foreground()
        f.telemetry.rendered(f.current, "not_required")
        f.clock += 4.seconds
        f.telemetry.surface(ReaderSurface(settingsVisible = true))
        f.clock += 2.seconds
        f.telemetry.externalUi(true)
        f.clock += 20.seconds
        f.telemetry.externalUi(false)
        f.clock += 1.seconds
        f.telemetry.surface(ReaderSurface(modalCommentsVisible = true))
        f.clock += 3.seconds
        f.telemetry.foreground(false)
        f.clock += 30.seconds
        val summary = f.telemetry.summary()
        assertEquals(10.0, summary["reader_foreground_seconds"])
        assertEquals(4.0, summary["reader_unobstructed_seconds"])
        assertEquals(3.0, summary["settings_visible_seconds"])
        assertEquals(3.0, summary["comment_sheet_visible_seconds"])
    }

    @Test fun pagesAreIdempotentAndDwellPausesWithoutLosingTheSettingsSession() {
        val f = Fixture()
        f.foreground()
        f.telemetry.settings.open()
        f.telemetry.settings.pageShown("settings")
        f.clock += 2.seconds
        f.telemetry.settings.pageShown("font_list")
        f.telemetry.settings.pageShown("font_list")
        f.clock += 3.seconds
        val picker = f.telemetry.operation()
        f.telemetry.externalUi(true)
        f.clock += 20.seconds
        f.telemetry.foreground(false)
        f.clock += 20.seconds
        f.foreground("reading-2")
        f.telemetry.externalUi(false)
        f.clock += 1.seconds
        picker.finish(ReaderDetailAction.FILE_PICKER_CLOSED, "cancelled")
        val summary = f.telemetry.settings.close("close_button")
        val viewed = f.events(ReaderDetailAction.SETTINGS_PAGE_VIEWED)
        val left = f.events(ReaderDetailAction.SETTINGS_PAGE_LEFT)
        assertEquals(2, viewed.size)
        assertEquals(viewed[1]["page_visit_id"], left[1]["page_visit_id"])
        assertEquals(4_000L, left[1]["visible_duration_ms"])
        assertEquals(6_000L, summary["visible_duration_ms"])
        assertEquals(
            viewed[0]["settings_session_id"],
            f.event(ReaderDetailAction.FILE_PICKER_CLOSED)["settings_session_id"],
        )
        assertEquals("reading-1", f.event(ReaderDetailAction.FILE_PICKER_CLOSED)["started_reading_session_id"])
        assertEquals("reading-2", f.event(ReaderDetailAction.FILE_PICKER_CLOSED)["reading_session_id"])
    }

    @Test fun unchangedAndRevertedAdjustmentsStillRecordTheGesture() {
        val f = Fixture()
        f.foreground()
        val setting = ReaderSetting.FONT_SIZE
        f.telemetry.settings.adjustmentStarted(setting, "slider")
        f.telemetry.settings.adjustmentStarted(setting, "slider")
        f.telemetry.settings.adjustmentPreviewed(setting, 22)
        f.current = f.current.copy(fontSize = 22)
        f.telemetry.settings.adjustmentPreviewed(setting, 18)
        f.current = f.current.copy(fontSize = 18)
        f.clock += 1.seconds
        f.telemetry.settings.adjustmentFinished(setting)
        f.telemetry.settings.adjustmentFinished(setting)
        assertEquals(false, f.event(ReaderDetailAction.ADJUSTMENT_FINISHED)["changed"])
        assertEquals(2, f.event(ReaderDetailAction.ADJUSTMENT_FINISHED)["preview_change_count"])
        assertEquals(
            f.event(ReaderDetailAction.ADJUSTMENT_STARTED)["operation_id"],
            f.event(ReaderDetailAction.ADJUSTMENT_FINISHED)["operation_id"],
        )
    }

    @Test fun loadingWatchdogUsesForegroundTimeAndOnlyReportsOnce() {
        val f = Fixture()
        f.telemetry.foreground(true)
        f.clock += 4.seconds
        f.telemetry.tick(emptyMap())
        f.telemetry.foreground(false)
        f.clock += 100.seconds
        f.telemetry.tick(emptyMap())
        assertTrue(f.events.isEmpty())
        f.telemetry.foreground(true)
        f.clock += 1.seconds
        f.telemetry.tick(emptyMap())
        f.clock += 10.seconds
        f.telemetry.tick(emptyMap())
        assertEquals(5_000L, f.event(ReaderDetailAction.LOADING_DELAYED)["elapsed_ms"])
        assertEquals(false, f.event(ReaderDetailAction.LOADING_DELAYED)["font_ready"])
    }

    @Test fun actualFailurePreventsALaterMisleadingLoadingDelay() {
        val f = Fixture()
        f.telemetry.foreground(true)
        f.telemetry.rendering.phase = "passages"
        f.telemetry.rendering.failed("data_load_failed")
        f.telemetry.rendering.failed("duplicate")
        f.clock += 10.seconds
        f.telemetry.tick(emptyMap())
        assertEquals("passages", f.event(ReaderDetailAction.LOAD_FAILED)["phase"])
        assertTrue(f.events(ReaderDetailAction.LOADING_DELAYED).isEmpty())
    }

    @Test fun settingsApplyMatchesTheLatestTargetAndReportsRealRestoreOutcome() {
        val f = Fixture()
        f.foreground()
        val initial = f.current
        f.current = initial.copy(fontSize = 22)
        val first = f.telemetry.settingsChanged(initial, f.current, true)
        val secondTarget = initial.copy(fontSize = 26)
        val second = f.telemetry.settingsChanged(f.current, secondTarget, true)
        f.telemetry.rendered(f.current, "preserved")
        assertEquals(1, f.events(ReaderDetailAction.SETTINGS_APPLY_RESULT).size)
        f.current = secondTarget
        f.telemetry.rendered(f.current, "cancelled")
        val results = f.events(ReaderDetailAction.SETTINGS_APPLY_RESULT)
        assertEquals(first, results[0]["settings_change_id"])
        assertEquals("superseded", results[0]["result"])
        assertEquals(second, results[1]["settings_change_id"])
        assertEquals("cancelled", results[1]["position_restore_result"])
    }

    @Test fun applyTimeoutPausesInThePicker() {
        val f = Fixture()
        f.foreground()
        val target = f.current.copy(fontSize = 22)
        val id = f.telemetry.settingsChanged(f.current, target, true)
        f.telemetry.externalUi(true)
        f.clock += 30.seconds
        f.telemetry.externalUi(false)
        f.clock += 4.seconds
        f.telemetry.tick(emptyMap())
        assertTrue(f.events(ReaderDetailAction.SETTINGS_APPLY_RESULT).isEmpty())
        f.clock += 1.seconds
        f.telemetry.tick(emptyMap())
        assertEquals(id, f.event(ReaderDetailAction.SETTINGS_APPLY_RESULT)["settings_change_id"])
        assertEquals("render_timeout", f.event(ReaderDetailAction.SETTINGS_APPLY_RESULT)["error_code"])
    }

    @Test fun checkpointCountersAreCumulativeAndRestartForEachSession() {
        val f = Fixture()
        f.foreground()
        f.telemetry.rendered(f.current, "not_required")
        f.clock += 30.seconds
        f.telemetry.tick(mapOf("passages_read" to 2))
        f.telemetry.tick(mapOf("passages_read" to 2))
        f.clock += 30.seconds
        f.telemetry.tick(mapOf("passages_read" to 4))
        val checkpoints = f.events(ReaderDetailAction.ENGAGEMENT_CHECKPOINT)
        assertEquals(listOf(1, 2), checkpoints.map { it["checkpoint_sequence"] })
        assertEquals(listOf(30.0, 60.0), checkpoints.map { it["reader_unobstructed_seconds"] })
        assertEquals(listOf(2, 4), checkpoints.map { it["passages_read"] })
        f.telemetry.foreground(false)
        f.foreground("reading-2")
        assertEquals(0.0, f.telemetry.summary()["reader_unobstructed_seconds"])
    }

    @Test fun hiddenPeriodsEndOnBackgroundAndDoNotIncludeBackgroundTime() {
        val f = Fixture()
        f.foreground()
        f.telemetry.rendered(f.current, "not_required")
        f.telemetry.barsToggled(false, "blank_tap", "left_margin")
        f.clock += 3.seconds
        f.telemetry.foreground(false)
        f.clock += 50.seconds
        f.telemetry.foreground(true)
        f.clock += 2.seconds
        f.telemetry.barsToggled(true, "accessibility", "unknown")
        val periods = f.events(ReaderDetailAction.BARS_HIDDEN_PERIOD_ENDED)
        assertEquals(listOf(3_000L, 2_000L), periods.map { it["hidden_duration_ms"] })
        assertEquals(5.0, f.telemetry.summary()["bars_hidden_seconds"])
        assertEquals(1, f.telemetry.summary()["bars_hide_count"])
        assertEquals(1, f.telemetry.summary()["bars_show_count"])
    }

    @Test fun operationCompletesOnceAndDoesNotLeakFontFileInformation() {
        val f = Fixture()
        f.foreground()
        val operation = f.telemetry.operation()
        operation.started(ReaderDetailAction.FILE_PICKER_OPENED)
        operation.finish(ReaderDetailAction.FILE_PICKER_CLOSED, "cancelled")
        operation.finish(ReaderDetailAction.FILE_PICKER_CLOSED, "failed")
        assertEquals(operation.id, f.event(ReaderDetailAction.FILE_PICKER_OPENED)["operation_id"])
        assertEquals(operation.id, f.event(ReaderDetailAction.FILE_PICKER_CLOSED)["operation_id"])
        assertEquals(f.events.size, f.events.map { it.properties["event_id"] }.distinct().size)
    }

    @Test fun chapterNavigationWaitsForItsActualTargetAndTitlesDeduplicatePerSession() {
        val f = Fixture()
        f.foreground()
        val chapter = ChapterUiModel(7, 20, 2, 10, "Chapter")
        val selected = f.telemetry.navigation.selected(chapter, 1)
        f.telemetry.navigation.reached(9)
        assertTrue(f.events(ReaderDetailAction.CHAPTER_NAVIGATION_RESULT).isEmpty())
        f.telemetry.navigation.reached(10)
        assertEquals(selected["navigation_id"], f.event(ReaderDetailAction.CHAPTER_NAVIGATION_RESULT)["navigation_id"])
        f.telemetry.chapterTitleShown(chapter)
        f.telemetry.chapterTitleShown(chapter)
        f.foreground("reading-2")
        f.telemetry.chapterTitleShown(chapter)
        assertEquals(2, f.events(ReaderDetailAction.CHAPTER_TITLE_SHOWN).size)
    }

    @Test fun checkpointIntervalCountsForegroundTimeAndDuplicateLifecycleCallsAreHarmless() {
        val f = Fixture()
        f.foreground()
        f.telemetry.rendered(f.current, "not_required")
        f.clock += 20.seconds
        f.telemetry.externalUi(true)
        f.clock += 100.seconds
        f.telemetry.externalUi(false)
        f.telemetry.tick(emptyMap())
        assertTrue(f.events(ReaderDetailAction.ENGAGEMENT_CHECKPOINT).isEmpty())
        f.clock += 10.seconds
        f.telemetry.tick(emptyMap())
        assertEquals(30.0, f.event(ReaderDetailAction.ENGAGEMENT_CHECKPOINT)["reader_foreground_seconds"])
        f.telemetry.barsToggled(false, "blank_tap", "body_blank")
        f.clock += 2.seconds
        f.telemetry.foreground(true)
        f.clock += 1.seconds
        f.telemetry.barsToggled(true, "blank_tap", "body_blank")
        assertEquals(3_000L, f.event(ReaderDetailAction.BARS_HIDDEN_PERIOD_ENDED)["hidden_duration_ms"])
    }

    @Test fun coveredButLaidOutBodyDoesNotCountExposureOrReportASpuriousLoadingDelay() {
        val f = Fixture()
        f.foreground()
        f.telemetry.surface(
            ReaderSurface(dataState = "success", fontReady = true, layoutReady = true, settingsVisible = true),
        )
        f.telemetry.rendered(f.current, "not_required")
        f.clock += 10.seconds
        f.telemetry.tick(emptyMap())
        assertTrue(f.events(ReaderDetailAction.CONTENTS_SHOWN).isEmpty())
        assertTrue(f.events(ReaderDetailAction.LOADING_DELAYED).isEmpty())
        f.telemetry.surface(ReaderSurface(dataState = "success", fontReady = true, layoutReady = true))
        f.telemetry.rendered(f.current, "not_required")
        assertEquals(1, f.events(ReaderDetailAction.CONTENTS_SHOWN).size)
    }

    @Test fun temporaryFallbackReportsTheDisplayedFontWithoutReplacingTheSelectedFont() {
        val f = Fixture()
        f.current = f.current.copy(font = ReaderFont.Added("a".repeat(64)))
        f.foreground()
        f.telemetry.surface(
            ReaderSurface(
                dataState = "success",
                fontReady = true,
                layoutReady = true,
                displayedFont = ReaderFont.Default,
                fontReadFailed = true,
            ),
        )
        f.telemetry.rendered(f.current.copy(font = ReaderFont.Default), "not_required")
        val shown = f.event(ReaderDetailAction.CONTENTS_SHOWN)
        assertEquals("custom", shown["reader_font"])
        assertEquals("gowun_dodum", shown["displayed_font_key"])
        assertEquals(true, shown["font_read_failed"])
        assertEquals(false, f.telemetry.summary()["used_custom_font"])
        f.telemetry.surface(
            ReaderSurface(
                dataState = "success",
                fontReady = true,
                layoutReady = true,
                displayedFont = f.current.font,
            ),
        )
        f.telemetry.rendered(f.current, "preserved")
        assertEquals(true, f.telemetry.summary()["used_custom_font"])
        assertEquals("custom", f.telemetry.context()["displayed_font_key"])
        assertEquals(false, f.telemetry.context()["font_read_failed"])
    }

    @Test fun fontIdentityIsInstallationLocalAndSelectionOriginPersistsSeparatelyFromItsValue() {
        val preferences = ReaderPreferences(ReaderTestSettings())
        assertEquals(ReaderFontSelectionOrigin.DEFAULT, preferences.getFontSelectionOrigin())
        preferences.saveFont(ReaderFont.Default)
        assertEquals(ReaderFontSelectionOrigin.USER, preferences.getFontSelectionOrigin())
        preferences.resetSettings()
        assertEquals(ReaderFontSelectionOrigin.RESET, preferences.getFontSelectionOrigin())
        val first = ReaderFont.Added("a".repeat(64))
        val second = ReaderFont.Added("b".repeat(64))
        val id = preferences.fontAnalyticsId(first)
        assertEquals(id, preferences.fontAnalyticsId(first))
        assertNotEquals(id, preferences.fontAnalyticsId(second))
        assertNotEquals(id, ReaderPreferences(ReaderTestSettings()).fontAnalyticsId(first))
        val event =
            ReaderSettingsChanged(
                ReaderSettings(font = first),
                ReaderSettings(font = second),
                ReaderSettingsChangeTrigger.FONT,
                1,
                "s",
                preferences::fontAnalyticsId,
            )
        assertEquals("custom", event.properties["reader_font"])
        assertEquals(listOf("reader_font", "reader_custom_font_id"), event.properties["changed_fields"])
        assertFalse(event.properties.toString().contains(first.id))
        assertFalse(event.properties.toString().contains(second.id))
    }
}
