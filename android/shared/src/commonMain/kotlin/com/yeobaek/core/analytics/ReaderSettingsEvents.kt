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

fun ReaderFont.analyticsKey(): String = when (this) {
    is ReaderFont.BuiltIn -> key
    is ReaderFont.Added -> "custom"
}

fun ReaderSettings.analyticsProperties(customFontId: (ReaderFont.Added) -> String? = { null }): Map<String, Any> =
    mapOf(
        "reader_theme" to theme.value,
        "font_size" to fontSize,
        "line_spacing_percent" to lineSpacingPercent,
        "paragraph_spacing" to paragraphSpacing,
        "horizontal_margin" to horizontalMargin,
        "reader_font" to font.analyticsKey(),
        "reader_font_source" to when (font) {
            ReaderFont.BuiltIn.SYSTEM -> "system"
            is ReaderFont.BuiltIn -> "provided"
            is ReaderFont.Added -> "custom"
        },
    ) +
        (
            (font as? ReaderFont.Added)?.let { added ->
                customFontId(added)?.let { mapOf("reader_custom_font_id" to it) }
            } ?: emptyMap()
            )

data class ReaderSettingsChanged(
    val previous: ReaderSettings,
    val current: ReaderSettings,
    val trigger: ReaderSettingsChangeTrigger,
    val bookId: Long?,
    val readingSessionId: String?,
    val customFontId: (ReaderFont.Added) -> String? = { null },
    val details: Map<String, Any> = emptyMap(),
) : AnalyticsEvent {
    override val name = "reader_settings_changed"
    override val properties = buildMap {
        val before = previous.analyticsProperties(customFontId)
        val after = current.analyticsProperties(customFontId)
        putAll(after)
        putAll(before.mapKeys { (key, _) -> "from_$key" })
        put(
            "changed_fields",
            (before.keys + after.keys).filter {
                before[it] != after[it] || (it == "reader_font" && previous.font != current.font)
            },
        )
        put("trigger", trigger.value)
        bookId?.let { put("book_id", it) }
        readingSessionId?.let { put("reading_session_id", it) }
        putAll(details)
    }
}
