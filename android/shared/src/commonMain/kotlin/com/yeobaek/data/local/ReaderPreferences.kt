package com.yeobaek.data.local

import com.russhwolf.settings.Settings
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme

class ReaderPreferences(
    private val settings: Settings,
) {
    fun getSettings(): ReaderSettings {
        var result = ReaderSettings(
            theme = ReaderTheme.entries.firstOrNull { it.value == settings.getStringOrNull(THEME) }
                ?: ReaderTheme.DEFAULT,
        )
        ReaderSetting.entries.forEach { setting ->
            result = result.with(setting, settings.getInt(setting.key, setting.defaultValue))
        }
        return result
    }

    fun saveSettings(value: ReaderSettings) {
        ReaderSetting.entries.forEach { setting -> settings.putInt(setting.key, value[setting]) }
        settings.putString(THEME, value.theme.value)
    }

    fun resetSettings(): ReaderSettings = ReaderSettings().also(::saveSettings)

    fun saveFontSize(fontSize: Int) {
        settings.putInt(FONT_SIZE, fontSize)
    }

    fun getFontSize(): Int? = settings.getIntOrNull(FONT_SIZE)

    companion object {
        private const val FONT_SIZE = "readerFontSize"
        private const val THEME = "readerTheme"
    }
}
