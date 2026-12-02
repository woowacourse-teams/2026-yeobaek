package com.yeobaek.feature.reader

import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderFontSelectionOrigin
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.core.readersettings.ReaderTheme
import com.yeobaek.data.local.ReaderPreferences

class ReaderSettingsEditor(
    private val preferences: ReaderPreferences,
    private val current: () -> ReaderSettings,
    private val onChange: (ReaderSettings) -> Unit,
) {
    private val pendingSettings = mutableSetOf<ReaderSetting>()

    fun update(setting: ReaderSetting, value: Int, beforeChange: (ReaderSettings) -> Unit = {}) {
        val previous = current()
        val target = previous.with(setting, value)
        if (target == previous) return
        beforeChange(target)
        pendingSettings.add(setting)
        onChange(target)
    }

    fun selectTheme(theme: ReaderTheme) {
        onChange(current().copy(theme = theme))
        preferences.saveTheme(theme)
        persist()
    }

    fun selectFont(
        font: ReaderFont,
        origin: ReaderFontSelectionOrigin = ReaderFontSelectionOrigin.USER,
        beforeChange: (ReaderSettings) -> Unit = {
        },
    ) {
        val target = current().copy(font = font)
        if (target != current()) beforeChange(target)
        onChange(target)
        preferences.saveFont(font, origin)
        persist()
    }

    fun reset() {
        onChange(preferences.resetSettings())
        pendingSettings.clear()
    }

    fun persist() {
        if (pendingSettings.isEmpty()) return
        val selection = current()
        pendingSettings.forEach { setting -> preferences.saveSetting(setting, selection[setting]) }
        pendingSettings.clear()
    }
}
