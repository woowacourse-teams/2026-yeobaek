package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.analytics.ReaderDetailEvent
import com.yeobaek.core.analytics.analyticsKey
import com.yeobaek.core.analytics.analyticsProperties
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderFontSelectionOrigin
import com.yeobaek.core.readersettings.ReaderSettings
import com.yeobaek.feature.reader.model.ChapterUiModel
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

class ReaderTelemetry(
    private val current: () -> ReaderSettings,
    private val emit: (ReaderDetailEvent) -> Unit,
    private val customFontId: (ReaderFont.Added) -> String? = { null },
    private val fontOrigin: () -> ReaderFontSelectionOrigin = { ReaderFontSelectionOrigin.UNKNOWN },
    timeSource: TimeSource = TimeSource.Monotonic,
) {
    val visitId = Uuid.random().toString()
    private val mark = timeSource.markNow()
    private fun now() = mark.elapsedNow().inWholeMilliseconds
    private val engagement = ReaderEngagement(::now)
    val settings = ReaderSettingsAnalytics(::now, current, { it.analyticsProperties(customFontId) }, ::record)
    internal val rendering = ReaderRenderingAnalytics(::now, ::record, { it.analyticsProperties(customFontId) })
    internal val navigation = ReaderNavigationAnalytics(::now, ::record)
    private var sessionId: String? = null
    private var lastCheckpoint = 0L
    private var checkpointSequence = 0
    private var hiddenPeriodStarted: Long? = null
    var externalUiVisible by mutableStateOf(false)
        private set
    var fallbackReason = "unknown"
    var settingsCloseReason = "system_dismiss"

    val displayedFont: ReaderFont get() = engagement.surface.displayedFont ?: current().font

    fun context(): Map<String, Any> = buildMap {
        put("reader_visit_id", visitId)
        put("reader_ui_version", 2)
        put("reader_defaults_version", 2)
        put("default_font_key", ReaderFont.Default.key)
        put("is_default_font", current().font == ReaderFont.Default)
        put("font_selection_origin", fontOrigin().value)
        putAll(fontProperties(displayedFont, "displayed"))
        put("font_read_failed", engagement.surface.fontReadFailed)
        put("orientation", engagement.surface.orientation)
        put("device_type", engagement.surface.deviceType)
        put("platform", engagement.surface.platform)
        sessionId?.let { put("reading_session_id", it) }
        settings.sessionId?.let { put("settings_session_id", it) }
        putAll(settings.pageContext())
    }

    fun record(action: ReaderDetailAction, properties: Map<String, Any> = emptyMap()) {
        emit(
            ReaderDetailEvent(
                action,
                current().analyticsProperties(customFontId) +
                    context() +
                    mapOf("event_id" to Uuid.random().toString()) +
                    properties,
            ),
        )
    }

    fun startSession(id: String?) {
        if (id == null || sessionId == id) return
        sessionId = id
        engagement.newSession()
        lastCheckpoint = 0
        checkpointSequence = 0
    }

    fun foreground(value: Boolean, reason: String = "background") {
        if (engagement.foreground == value) return
        if (!value) endHiddenPeriod(reason)
        engagement.foreground(value)
        rendering.foreground(value && !engagement.externalUi)
        navigation.foreground(value && !engagement.externalUi)
        settings.visible(value && !engagement.externalUi)
        if (value && !engagement.externalUi && !engagement.surface.barsVisible) hiddenPeriodStarted = now()
    }

    fun externalUi(value: Boolean) {
        if (engagement.externalUi == value) return
        externalUiVisible = value
        if (value) endHiddenPeriod("external_ui")
        engagement.externalUi(value)
        if (!value && engagement.foreground && !engagement.surface.barsVisible) hiddenPeriodStarted = now()
        settings.visible(engagement.foreground && !value)
        rendering.foreground(engagement.foreground && !value)
        navigation.foreground(engagement.foreground && !value)
    }

    fun surface(value: ReaderSurface) {
        engagement.surface(value)
    }

    fun rendered(actual: ReaderSettings, restoreResult: String) {
        val id = sessionId ?: return
        if (engagement.foreground &&
            !engagement.externalUi &&
            actual.font is ReaderFont.Added
        ) {
            engagement.usedCustomFont = true
        }
        if (rendering.rendered(
                id,
                actual,
                engagement.foreground && !engagement.externalUi,
                restoreResult,
                !engagement.surface.settingsVisible &&
                    !engagement.surface.contentsOverlay &&
                    !engagement.surface.modalCommentsVisible,
            )
        ) {
            engagement.shown()
        }
    }

    fun tick(readingProperties: Map<String, Any>) {
        if (!engagement.foreground || engagement.externalUi) return
        rendering.tick(engagement.surface)
        val activeMs = engagement.foregroundMillis()
        if (sessionId != null && engagement.contentsShown && activeMs - lastCheckpoint >= 30_000) {
            lastCheckpoint = activeMs
            checkpointSequence++
            record(
                ReaderDetailAction.ENGAGEMENT_CHECKPOINT,
                engagement.summary() +
                    readingProperties +
                    mapOf("checkpoint_sequence" to checkpointSequence),
            )
        }
    }

    fun summary() = engagement.summary()

    fun settingsChanged(previous: ReaderSettings, target: ReaderSettings, restoreRequired: Boolean): String {
        engagement.settingsChanges++
        if (previous.font != target.font) engagement.fontChanges++
        settings.changed()
        return rendering.settingsChanged(
            target,
            restoreRequired,
            buildMap {
                settings.sessionId?.let { put("settings_session_id", it) }
                sessionId?.let { put("started_reading_session_id", it) }
                settings.pageContext()["page_visit_id"]?.let { put("started_page_visit_id", it) }
            },
        )
    }

    fun barsToggled(visible: Boolean, trigger: String, region: String) {
        val before = engagement.surface.barsVisible
        if (before == visible) return
        if (visible) {
            engagement.showCount++
            endHiddenPeriod("shown")
        } else {
            engagement.hideCount++
            hiddenPeriodStarted = now()
        }
        record(
            ReaderDetailAction.BARS_TOGGLED,
            mapOf(
                "from_visible" to before,
                "to_visible" to visible,
                "trigger" to trigger,
                "tap_region" to region,
                "comment_panel_visible" to engagement.surface.panelVisible,
            ),
        )
        engagement.surface(engagement.surface.copy(barsVisible = visible))
    }

    private fun endHiddenPeriod(reason: String) {
        val started = hiddenPeriodStarted ?: return
        hiddenPeriodStarted = null
        record(
            ReaderDetailAction.BARS_HIDDEN_PERIOD_ENDED,
            mapOf(
                "hidden_duration_ms" to now() - started,
                "end_reason" to reason,
            ),
        )
    }

    fun chapterTitleShown(chapter: ChapterUiModel) {
        val id = sessionId ?: return
        if (!engagement.foreground ||
            engagement.surface.settingsVisible ||
            engagement.surface.contentsOverlay ||
            engagement.surface.modalCommentsVisible ||
            engagement.externalUi
        ) {
            return
        }
        navigation.titleShown(id, chapter)
    }

    fun fontProperties(font: ReaderFont, prefix: String): Map<String, Any> = buildMap {
        put("${prefix}_font_key", font.analyticsKey())
        put(
            "${prefix}_font_source",
            when (font) {
                ReaderFont.BuiltIn.SYSTEM -> "system"
                is ReaderFont.BuiltIn -> "provided"
                is ReaderFont.Added -> "custom"
            },
        )
        if (font is ReaderFont.Added) customFontId(font)?.let { put("${prefix}_custom_font_id", it) }
    }

    fun operation(): ReaderTelemetryOperation = ReaderTelemetryOperation(
        Uuid.random().toString(),
        ::now,
        ::record,
        buildMap {
            settings.sessionId?.let { put("settings_session_id", it) }
            sessionId?.let { put("started_reading_session_id", it) }
            settings.pageContext()["page_visit_id"]?.let { put("started_page_visit_id", it) }
        },
    )
}

class ReaderTelemetryOperation internal constructor(
    val id: String,
    private val now: () -> Long,
    private val emit: (ReaderDetailAction, Map<String, Any>) -> Unit,
    private val context: Map<String, Any>,
) {
    private val started = now()
    private var complete = false
    fun started(action: ReaderDetailAction, properties: Map<String, Any> = emptyMap()) {
        emit(action, context + mapOf("operation_id" to id) + properties)
    }
    fun finish(action: ReaderDetailAction, result: String, properties: Map<String, Any> = emptyMap()) {
        if (complete) return
        complete = true
        emit(
            action,
            context + mapOf("operation_id" to id, "duration_ms" to now() - started, "result" to result) + properties,
        )
    }
}
