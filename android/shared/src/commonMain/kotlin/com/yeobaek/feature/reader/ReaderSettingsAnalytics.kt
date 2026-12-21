package com.yeobaek.feature.reader

import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.core.readersettings.ReaderSettings
import kotlin.uuid.Uuid

class ReaderSettingsAnalytics internal constructor(
    private val now: () -> Long,
    private val current: () -> ReaderSettings,
    private val snapshot: (ReaderSettings) -> Map<String, Any>,
    private val emit: (ReaderDetailAction, Map<String, Any>) -> Unit,
) {
    var sessionId: String? = null
        private set
    private var initial = ReaderSettings()
    private var openedAt = 0L
    private var page: String? = null
    private var pageVisitId = ""
    private var pageMs = 0L
    private var visibleMs = 0L
    private var pageUpdatedAt = 0L
    private var visible = false
    private var hadChanges = false
    private var adjustments = mutableMapOf<ReaderSetting, Adjustment>()

    fun pageContext(): Map<String, Any> = page?.let {
        mapOf("settings_page" to it, "page_visit_id" to pageVisitId)
    }.orEmpty()

    fun open() {
        if (sessionId != null) return
        sessionId = Uuid.random().toString()
        initial = current()
        openedAt = now()
        pageUpdatedAt = now()
        pageMs = 0
        visibleMs = 0
        hadChanges = false
    }

    private fun accrue() {
        val at = now()
        if (visible && sessionId != null && page != null) {
            val delta = (at - pageUpdatedAt).coerceAtLeast(0)
            pageMs += delta
            visibleMs += delta
        }
        pageUpdatedAt = at
    }

    fun visible(value: Boolean) {
        accrue()
        visible = value
    }

    fun pageShown(next: String, reason: String = "navigation") {
        if (sessionId == null) open()
        if (page == next) return
        val previous = page
        pageLeft(reason)
        page = next
        pageMs = 0
        pageUpdatedAt = now()
        pageVisitId = Uuid.random().toString()
        emit(
            ReaderDetailAction.SETTINGS_PAGE_VIEWED,
            buildMap {
                put("page", next)
                put("page_visit_id", pageVisitId)
                previous?.let { put("previous_page", it) }
            },
        )
    }

    private fun pageLeft(reason: String) {
        accrue()
        val previous = page ?: return
        emit(
            ReaderDetailAction.SETTINGS_PAGE_LEFT,
            mapOf(
                "page" to previous,
                "page_visit_id" to pageVisitId,
                "visible_duration_ms" to pageMs,
                "exit_reason" to reason,
            ),
        )
        page = null
    }

    fun changed() {
        if (sessionId != null) hadChanges = true
    }

    fun adjustmentStarted(setting: ReaderSetting, interaction: String) {
        val existing = adjustments[setting]
        if (existing != null) {
            existing.interaction = interaction
            return
        }
        val adjustment = Adjustment(Uuid.random().toString(), current()[setting], now(), interaction)
        adjustments[setting] = adjustment
        emit(
            ReaderDetailAction.ADJUSTMENT_STARTED,
            mapOf(
                "operation_id" to adjustment.id,
                "setting_key" to setting.key,
                "from_value" to adjustment.initial,
                "interaction_type" to interaction,
            ),
        )
    }

    fun adjustmentPreviewed(setting: ReaderSetting, value: Int) {
        if (setting !in adjustments) adjustmentStarted(setting, "slider")
        adjustments[setting]?.let {
            if (it.last != value) {
                it.changes++
                it.last = value
            }
        }
    }

    fun adjustmentFinished(setting: ReaderSetting) {
        val adjustment = adjustments.remove(setting) ?: return
        val final = current()[setting]
        emit(
            ReaderDetailAction.ADJUSTMENT_FINISHED,
            mapOf(
                "operation_id" to adjustment.id,
                "setting_key" to setting.key,
                "from_value" to adjustment.initial,
                "to_value" to final,
                "changed" to (adjustment.initial != final),
                "duration_ms" to now() - adjustment.started,
                "preview_change_count" to adjustment.changes,
                "interaction_type" to adjustment.interaction,
            ),
        )
    }

    fun resetClicked() {
        val before = snapshot(current())
        val defaults = snapshot(ReaderSettings())
        emit(
            ReaderDetailAction.RESET_CLICKED,
            mapOf(
                "was_already_default" to (current() == ReaderSettings()),
                "changed_fields" to (before.keys + defaults.keys).filter { before[it] != defaults[it] },
            ),
        )
    }

    fun close(reason: String): Map<String, Any> {
        val id = sessionId ?: return emptyMap()
        adjustments.keys.toList().forEach(::adjustmentFinished)
        val lastPage = page ?: "settings"
        pageLeft(reason)
        val before = snapshot(initial)
        val after = snapshot(current())
        val result = mapOf(
            "settings_session_id" to id,
            "close_reason" to reason,
            "visible_duration_ms" to visibleMs,
            "duration_ms" to now() - openedAt,
            "had_changes" to hadChanges,
            "net_changed_fields" to (before.keys + after.keys).filter { before[it] != after[it] },
            "last_page" to lastPage,
        )
        sessionId = null
        return result
    }

    private class Adjustment(val id: String, val initial: Int, val started: Long, var interaction: String) {
        var changes = 0
        var last = initial
    }
}
