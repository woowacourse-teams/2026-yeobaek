package com.yeobaek.data.local

import com.russhwolf.settings.Settings
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderFontSelectionOrigin
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import kotlin.uuid.Uuid

class ReaderPreferences(
    private val settings: Settings,
) {
    fun getSettings(): ReaderSettings {
        var result = ReaderSettings(
            font = ReaderFont.fromStored(settings.getStringOrNull(FONT)),
            theme = ReaderTheme.entries.firstOrNull { it.value == settings.getStringOrNull(THEME) }
                ?: ReaderTheme.DEFAULT,
        )
        ReaderSetting.entries.forEach { setting ->
            result = result.with(setting, settings.getInt(setting.key, setting.defaultValue))
        }
        return result
    }

    fun saveSettings(value: ReaderSettings, fontOrigin: ReaderFontSelectionOrigin = ReaderFontSelectionOrigin.USER) {
        ReaderSetting.entries.forEach { setting -> saveSetting(setting, value[setting]) }
        saveTheme(value.theme)
        saveFont(value.font, fontOrigin)
    }

    fun saveSetting(setting: ReaderSetting, value: Int) {
        settings.putInt(setting.key, value)
    }

    fun saveTheme(theme: ReaderTheme) {
        settings.putString(THEME, theme.value)
    }

    fun saveFont(font: ReaderFont, origin: ReaderFontSelectionOrigin = ReaderFontSelectionOrigin.USER) {
        settings.putString(FONT, font.key)
        settings.putString("readerFontSelectionOrigin", origin.value)
    }

    fun getFontSelectionOrigin(): ReaderFontSelectionOrigin {
        val saved = settings.getStringOrNull("readerFontSelectionOrigin")
        ReaderFontSelectionOrigin.entries.firstOrNull { it.value == saved }?.let { return it }
        val key = settings.getStringOrNull(FONT) ?: return ReaderFontSelectionOrigin.DEFAULT
        return if (ReaderFont.fromStored(key).key !=
            key
        ) {
            ReaderFontSelectionOrigin.MIGRATION
        } else {
            ReaderFontSelectionOrigin.UNKNOWN
        }
    }

    fun fontAnalyticsId(font: ReaderFont.Added): String {
        val key = "readerFontAnalyticsId:${font.id}"
        return settings.getStringOrNull(key) ?: Uuid.random().toString().also { settings.putString(key, it) }
    }

    fun resetSettings(): ReaderSettings = ReaderSettings().also { saveSettings(it, ReaderFontSelectionOrigin.RESET) }

    companion object {
        private const val THEME = "readerTheme"
        private const val FONT = "readerFont"
    }
}
