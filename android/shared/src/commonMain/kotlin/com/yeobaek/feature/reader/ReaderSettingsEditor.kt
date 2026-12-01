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

    fun update(setting: ReaderSetting, value: Int, beforeChange: (ReaderSettings) -> Unit = {}) {
        change(current().with(setting, value), beforeChange)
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

    private fun change(settings: ReaderSettings, beforeChange: (ReaderSettings) -> Unit = {}) {
        if (settings == current()) return
        beforeChange(settings)
        hasChanges = true
        onChange(settings)
    }
}
