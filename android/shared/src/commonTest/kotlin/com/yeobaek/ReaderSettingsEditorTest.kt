package com.yeobaek

import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.feature.reader.ReaderSettingsEditor
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderSettingsEditorTest {
    @Test
    fun sliderChangesUpdateTheScreenBeforePersistingTheFinalValue() {
        val preferences = ReaderPreferences(ReaderTestSettings())
        var displayed = ReaderSettings()
        val editor = ReaderSettingsEditor(preferences, { displayed }, { displayed = it })

        editor.update(ReaderSetting.LINE_SPACING, 160)
        editor.update(ReaderSetting.HORIZONTAL_MARGIN, 48)

        assertEquals(ReaderSettings(lineSpacingPercent = 160, horizontalMargin = 48), displayed)
        assertEquals(ReaderSettings(), preferences.getSettings())
        editor.persist()
        assertEquals(displayed, preferences.getSettings())
    }

    @Test
    fun themeSelectionImmediatelyPersistsPendingSliderChanges() {
        val preferences = ReaderPreferences(ReaderTestSettings())
        var displayed = ReaderSettings()
        val editor = ReaderSettingsEditor(preferences, { displayed }, { displayed = it })
        editor.update(ReaderSetting.PARAGRAPH_SPACING, 48)

        editor.selectTheme(ReaderTheme.DARK)

        assertEquals(ReaderSettings(paragraphSpacing = 48, theme = ReaderTheme.DARK), preferences.getSettings())
    }

    @Test
    fun resetReplacesPendingChangesAndInvalidValuesDoNotChangeSettings() {
        val preferences = ReaderPreferences(ReaderTestSettings())
        var displayed = ReaderSettings()
        val editor = ReaderSettingsEditor(preferences, { displayed }, { displayed = it })
        editor.update(ReaderSetting.HORIZONTAL_MARGIN, 16)

        editor.reset()
        editor.update(ReaderSetting.FONT_SIZE, 999)
        editor.persist()

        assertEquals(ReaderSettings(), displayed)
        assertEquals(ReaderSettings(), preferences.getSettings())
    }
}
