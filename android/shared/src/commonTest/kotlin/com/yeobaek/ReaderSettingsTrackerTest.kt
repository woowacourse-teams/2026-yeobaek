package com.yeobaek

import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.ReaderSettingsChangeTrigger
import com.yeobaek.core.analytics.ReaderSettingsChanged
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.feature.reader.ReaderSettingsTracker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ReaderSettingsTrackerTest {
    @Test
    fun fontChangesRecordBothChoicesAndTheirSource() {
        val events = mutableListOf<AnalyticsEvent>()
        val tracker = ReaderSettingsTracker(ReaderSettings(), events::add)
        tracker.commit(
            ReaderSettings(font = ReaderFont.BuiltIn.RIDIBATANG),
            ReaderSettingsChangeTrigger.FONT,
            42,
            "session",
        )
        val event = assertIs<ReaderSettingsChanged>(events.single())
        assertEquals("gowun_dodum", event.properties["from_reader_font"])
        assertEquals("ridibatang", event.properties["reader_font"])
        assertEquals("provided", event.properties["reader_font_source"])
        assertEquals(listOf("reader_font"), event.properties["changed_fields"])
    }

    @Test
    fun switchingCustomFontsRemainsAFontChangeWhenNoIdentityResolverIsProvided() {
        val event = ReaderSettingsChanged(
            ReaderSettings(font = ReaderFont.Added("a".repeat(64))),
            ReaderSettings(font = ReaderFont.Added("b".repeat(64))),
            ReaderSettingsChangeTrigger.FONT,
            null,
            null,
        )
        assertEquals(listOf("reader_font"), event.properties["changed_fields"])
        assertEquals("custom", event.properties["reader_font"])
    }

    @Test
    fun repeatedCommitEmitsOneChangeWithSessionIdentityAndPreviousValues() {
        val events = mutableListOf<AnalyticsEvent>()
        val tracker = ReaderSettingsTracker(ReaderSettings(), events::add)
        val selected = ReaderSettings(lineSpacingPercent = 160)

        tracker.commit(selected, ReaderSettingsChangeTrigger.ADJUSTMENT, 42, "session-1")
        tracker.commit(selected, ReaderSettingsChangeTrigger.DISMISS, 42, "session-1")

        val event = assertIs<ReaderSettingsChanged>(events.single())
        assertEquals(42L, event.properties["book_id"])
        assertEquals("session-1", event.properties["reading_session_id"])
        assertEquals(180, event.properties["from_line_spacing_percent"])
        assertEquals(160, event.properties["line_spacing_percent"])
        assertEquals(listOf("line_spacing_percent"), event.properties["changed_fields"])
    }

    @Test
    fun resetReportsTheLastCommittedSelectionAsItsPreviousState() {
        val events = mutableListOf<AnalyticsEvent>()
        val tracker = ReaderSettingsTracker(ReaderSettings(), events::add)
        tracker.commit(
            ReaderSettings(fontSize = 26, theme = ReaderTheme.DARK),
            ReaderSettingsChangeTrigger.THEME,
            42,
            "s",
        )

        tracker.commit(ReaderSettings(), ReaderSettingsChangeTrigger.RESET, 42, "s")

        assertEquals(2, events.size)
        val reset = assertIs<ReaderSettingsChanged>(events.last())
        assertEquals("reset", reset.properties["trigger"])
        assertEquals("dark", reset.properties["from_reader_theme"])
        assertEquals("default", reset.properties["reader_theme"])
        assertEquals(26, reset.properties["from_font_size"])
        assertEquals(18, reset.properties["font_size"])
    }

    @Test
    fun unchangedSettingsDoNotEmitAnEventWhenTheDialogCloses() {
        val events = mutableListOf<AnalyticsEvent>()
        val tracker = ReaderSettingsTracker(ReaderSettings(), events::add)

        tracker.commit(ReaderSettings(), ReaderSettingsChangeTrigger.DISMISS, null, null)

        assertTrue(events.isEmpty())
    }
}
