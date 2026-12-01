package com.yeobaek.feature.reader

import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.data.local.ReaderPreferences

class ReaderSettingsEditor(
    private val preferences: ReaderPreferences,
    private val current: () -> ReaderSettings,
    private val onChange: (ReaderSettings) -> Unit,
) {
    private var hasChanges = false

    fun update(setting: ReaderSetting, value: Int) {
        change(current().with(setting, value))
    }

    fun selectTheme(theme: ReaderTheme) {
        change(current().copy(theme = theme))
        persist()
    }

    fun reset() {
        onChange(preferences.resetSettings())
        hasChanges = false
    }

    fun persist() {
        if (!hasChanges) return
        preferences.saveSettings(current())
        hasChanges = false
    }

    private fun change(settings: ReaderSettings) {
        if (settings == current()) return
        hasChanges = true
        onChange(settings)
    }
}
