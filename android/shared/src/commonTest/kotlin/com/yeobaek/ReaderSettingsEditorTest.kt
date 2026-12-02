package com.yeobaek

import com.yeobaek.core.readersettings.ReaderFont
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
    fun selectingFontPreparesTheLayoutAndDoesNotOverwriteOtherReadersSettings() {
        val preferences = ReaderPreferences(ReaderTestSettings())
        var displayed = ReaderSettings()
        val editor = ReaderSettingsEditor(preferences, { displayed }, { displayed = it })
        preferences.saveTheme(ReaderTheme.DARK)
        preferences.saveSetting(ReaderSetting.HORIZONTAL_MARGIN, 52)
        editor.update(ReaderSetting.FONT_SIZE, 24)
        var prepared: ReaderSettings? = null
        editor.selectFont(ReaderFont.BuiltIn.GOWUN_BATANG) { prepared = it }
        assertEquals(displayed, prepared)
        assertEquals(ReaderFont.BuiltIn.GOWUN_BATANG, displayed.font)
        assertEquals(
            ReaderSettings(fontSize = 24, horizontalMargin = 52, theme = ReaderTheme.DARK, font = displayed.font),
            preferences.getSettings(),
        )
        editor.reset()
        assertEquals(ReaderFont.BuiltIn.GOWUN_DODUM, preferences.getSettings().font)
    }

    @Test
    fun staleReaderSavesOnlyItsEditedFieldsAndDoesNotRewriteThemOnLaterFlushes() {
        val store = ReaderTestSettings()
        val preferences = ReaderPreferences(store)
        var first = ReaderSettings()
        var second = ReaderSettings()
        val firstEditor = ReaderSettingsEditor(ReaderPreferences(store), { first }, { first = it })
        val secondEditor = ReaderSettingsEditor(ReaderPreferences(store), { second }, { second = it })
        firstEditor.update(ReaderSetting.FONT_SIZE, 26)
        secondEditor.update(ReaderSetting.LINE_SPACING, 160)
        secondEditor.update(ReaderSetting.PARAGRAPH_SPACING, 48)
        secondEditor.update(ReaderSetting.HORIZONTAL_MARGIN, 48)
        secondEditor.selectTheme(ReaderTheme.DARK)

        firstEditor.persist()

        val expected = ReaderSettings(26, 160, 48, 48, ReaderTheme.DARK)
        assertEquals(expected, preferences.getSettings())
        secondEditor.update(ReaderSetting.FONT_SIZE, 22)
        secondEditor.persist()
        firstEditor.persist()
        assertEquals(expected.copy(fontSize = 22), preferences.getSettings())
    }

    @Test
    fun staleThemeSelectionPreservesOtherReadersFieldsAndAlwaysSavesTheExplicitChoice() {
        val store = ReaderTestSettings()
        val preferences = ReaderPreferences(store)
        var first = ReaderSettings()
        var second = ReaderSettings()
        val firstEditor = ReaderSettingsEditor(ReaderPreferences(store), { first }, { first = it })
        val secondEditor = ReaderSettingsEditor(ReaderPreferences(store), { second }, { second = it })
        secondEditor.update(ReaderSetting.FONT_SIZE, 24)
        secondEditor.update(ReaderSetting.LINE_SPACING, 160)
        secondEditor.selectTheme(ReaderTheme.DARK)

        firstEditor.selectTheme(ReaderTheme.WHITE)

        val expected = ReaderSettings(fontSize = 24, lineSpacingPercent = 160, theme = ReaderTheme.WHITE)
        assertEquals(expected, preferences.getSettings())
        secondEditor.selectTheme(ReaderTheme.DARK)
        assertEquals(expected.copy(theme = ReaderTheme.DARK), preferences.getSettings())
        firstEditor.selectTheme(ReaderTheme.WHITE)
        assertEquals(expected, preferences.getSettings())
    }

    @Test
    fun explicitResetReplacesAllSavedSettingsAndClearsPendingEdits() {
        val store = ReaderTestSettings()
        val preferences = ReaderPreferences(store)
        var first = ReaderSettings()
        var second = ReaderSettings()
        val firstEditor = ReaderSettingsEditor(ReaderPreferences(store), { first }, { first = it })
        val secondEditor = ReaderSettingsEditor(ReaderPreferences(store), { second }, { second = it })
        firstEditor.update(ReaderSetting.FONT_SIZE, 26)
        secondEditor.update(ReaderSetting.LINE_SPACING, 160)
        secondEditor.selectTheme(ReaderTheme.DARK)

        firstEditor.reset()

        assertEquals(ReaderSettings(), preferences.getSettings())
        secondEditor.update(ReaderSetting.FONT_SIZE, 24)
        secondEditor.selectTheme(ReaderTheme.DARK)
        firstEditor.persist()
        assertEquals(ReaderSettings(fontSize = 24, theme = ReaderTheme.DARK), preferences.getSettings())
    }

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
