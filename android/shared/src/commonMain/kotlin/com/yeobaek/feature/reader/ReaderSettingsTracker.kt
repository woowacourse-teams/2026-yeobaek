package com.yeobaek.feature.reader

import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.ReaderSettingsChangeTrigger
import com.yeobaek.core.analytics.ReaderSettingsChanged
import com.yeobaek.core.readersettings.ReaderSettings

class ReaderSettingsTracker(
    initial: ReaderSettings,
    private val trackEvent: (AnalyticsEvent) -> Unit,
) {
    private var previous = initial

    fun commit(
        settings: ReaderSettings,
        trigger: ReaderSettingsChangeTrigger,
        bookId: Long?,
        readingSessionId: String?,
    ) {
        if (previous == settings) return
        trackEvent(ReaderSettingsChanged(previous, settings, trigger, bookId, readingSessionId))
        previous = settings
    }
}
