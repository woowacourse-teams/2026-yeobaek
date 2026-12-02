package com.yeobaek.core.analytics

import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings

enum class ReaderSettingsChangeTrigger(val value: String) {
    ADJUSTMENT("adjustment_finished"),
    THEME("theme_selected"),
    FONT("font_selected"),
    FONT_FALLBACK("font_fallback"),
    RESET("reset"),
    DISMISS("dismiss"),
    BACKGROUND("background"),
}

fun ReaderSettings.analyticsProperties(): Map<String, Any> = mapOf(
    "reader_theme" to theme.value,
    "font_size" to fontSize,
    "line_spacing_percent" to lineSpacingPercent,
    "paragraph_spacing" to paragraphSpacing,
    "horizontal_margin" to horizontalMargin,
    "reader_font" to font.key,
    "reader_font_source" to when (font) {
        ReaderFont.BuiltIn.SYSTEM -> "system"
        is ReaderFont.BuiltIn -> "provided"
        is ReaderFont.Added -> "custom"
    },
)

data class ReaderSettingsChanged(
    val previous: ReaderSettings,
    val current: ReaderSettings,
    val trigger: ReaderSettingsChangeTrigger,
    val bookId: Long?,
    val readingSessionId: String?,
) : AnalyticsEvent {
    override val name = "reader_settings_changed"
    override val properties = buildMap {
        val before = previous.analyticsProperties()
        val after = current.analyticsProperties()
        putAll(after)
        putAll(before.mapKeys { (key, _) -> "from_$key" })
        put("changed_fields", after.filter { (key, value) -> before[key] != value }.keys.toList())
        put("trigger", trigger.value)
        bookId?.let { put("book_id", it) }
        readingSessionId?.let { put("reading_session_id", it) }
    }
}
