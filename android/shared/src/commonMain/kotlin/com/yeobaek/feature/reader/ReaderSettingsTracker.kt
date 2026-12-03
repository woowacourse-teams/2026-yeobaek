package com.yeobaek.feature.reader

import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.ReaderSettingsChangeTrigger
import com.yeobaek.core.analytics.ReaderSettingsChanged
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings

class ReaderSettingsTracker(
    initial: ReaderSettings,
    private val trackEvent: (AnalyticsEvent) -> Unit,
    private val customFontId: (ReaderFont.Added) -> String? = { null },
) {
    private var previous = initial

    fun commit(
        settings: ReaderSettings,
        trigger: ReaderSettingsChangeTrigger,
        bookId: Long?,
        readingSessionId: String?,
        details: Map<String, Any> = emptyMap(),
    ) {
        if (previous == settings) return
        trackEvent(ReaderSettingsChanged(previous, settings, trigger, bookId, readingSessionId, customFontId, details))
        previous = settings
    }
}
