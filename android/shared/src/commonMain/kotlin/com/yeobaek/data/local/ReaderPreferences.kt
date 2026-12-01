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
        ReaderSetting.entries.forEach { setting -> saveSetting(setting, value[setting]) }
        saveTheme(value.theme)
    }

    fun saveSetting(setting: ReaderSetting, value: Int) {
        settings.putInt(setting.key, value)
    }

    fun saveTheme(theme: ReaderTheme) {
        settings.putString(THEME, theme.value)
    }

    fun resetSettings(): ReaderSettings = ReaderSettings().also(::saveSettings)

    companion object {
        private const val THEME = "readerTheme"
    }
}
