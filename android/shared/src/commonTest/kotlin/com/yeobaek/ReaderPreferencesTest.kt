package com.yeobaek

import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.data.local.ReaderPreferences
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderPreferencesTest {
    @Test
    fun retiredMaruburiSelectionUsesGowunDodumAndKeepsOtherSettings() {
        val store = ReaderTestSettings().apply {
            putString("readerFont", "maruburi")
            putInt("readerFontSize", 24)
            putString("readerTheme", ReaderTheme.DARK.value)
        }
        val preferences = ReaderPreferences(store)
        assertEquals(
            ReaderSettings(fontSize = 24, theme = ReaderTheme.DARK, font = ReaderFont.BuiltIn.GOWUN_DODUM),
            preferences.getSettings(),
        )
    }

    @Test
    fun fontChoiceSurvivesRecreationAndInvalidKeysKeepOtherSettings() {
        val store = ReaderTestSettings()
        val preferences = ReaderPreferences(store)
        val fonts = ReaderFont.BuiltIn.entries + ReaderFont.Added("a".repeat(64))
        for (font in fonts) {
            preferences.saveFont(font)
            assertEquals(font, ReaderPreferences(store).getSettings().font)
        }
        store.putString("readerFont", "custom:../../invalid")
        store.putInt("readerFontSize", 24)
        assertEquals(ReaderSettings(fontSize = 24), preferences.getSettings())
        preferences.saveFont(ReaderFont.BuiltIn.SYSTEM)
        preferences.resetSettings()
        assertEquals(ReaderSettings(), ReaderPreferences(store).getSettings())
    }

    @Test
    fun legacyFontSizeIsRetainedWhenNewSettingsAreAbsent() {
        val store = ReaderTestSettings().apply { putInt("readerFontSize", 24) }

        val restored = ReaderPreferences(store).getSettings()

        assertEquals(ReaderSettings(fontSize = 24), restored)
    }

    @Test
    fun invalidPersistedValuesFallBackWithoutDiscardingValidSettings() {
        val store = ReaderTestSettings().apply {
            putInt("readerFontSize", 19)
            putInt("readerLineSpacingPercent", -100)
            putInt("readerHorizontalMargin", 48)
            putString("readerTheme", "unknown")
        }

        val restored = ReaderPreferences(store).getSettings()

        assertEquals(ReaderSettings(horizontalMargin = 48), restored)
    }

    @Test
    fun settingsSurviveRecreationAndResetPersistsDefaults() {
        val store = ReaderTestSettings()
        val preferences = ReaderPreferences(store)
        val selection = ReaderSettings(24, 160, 48, 48, ReaderTheme.DARK)
        preferences.saveSettings(selection)
        assertEquals(selection, ReaderPreferences(store).getSettings())

        preferences.resetSettings()

        assertEquals(ReaderSettings(), ReaderPreferences(store).getSettings())
    }
}
