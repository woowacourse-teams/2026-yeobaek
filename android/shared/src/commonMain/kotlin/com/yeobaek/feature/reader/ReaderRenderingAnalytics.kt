package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.analytics.analyticsProperties
import com.yeobaek.core.readersettings.ReaderSettings
import kotlin.uuid.Uuid

internal class ReaderRenderingAnalytics(
    private val now: () -> Long,
    private val emit: (ReaderDetailAction, Map<String, Any>) -> Unit,
    private val snapshot: (ReaderSettings) -> Map<String, Any> = { it.analyticsProperties() },
) {
    var phase = "progress_restore"
    private var activeMs = 0L
    private var updatedAt = now()
    private var foreground = false
    private var delayed = false
    private var failed = false
    private var shownSession: String? = null
    private var bodyReady = false
    private var pending: Apply? = null
    var pendingId by mutableStateOf<String?>(null)
        private set

    fun foreground(value: Boolean) {
        accrue()
        foreground = value
    }
    private fun accrue() {
        val at = now()
        if (foreground) activeMs += (at - updatedAt).coerceAtLeast(0)
        updatedAt = at
    }

    fun tick(surface: ReaderSurface) {
        accrue()
        if (foreground &&
            !bodyReady &&
            !delayed &&
            !failed &&
            activeMs >= 5_000 &&
            (surface.dataState != "success" || surface.hasContents)
        ) {
            delayed = true
            emit(
                ReaderDetailAction.LOADING_DELAYED,
                mapOf(
                    "elapsed_ms" to activeMs,
                    "phase" to phase,
                    "data_state" to surface.dataState,
                    "font_ready" to surface.fontReady,
                    "layout_ready" to surface.layoutReady,
                ),
            )
        }
        pending?.takeIf { foreground && activeMs - it.started >= 5_000 }?.let {
            finish(it, "failed", "render_timeout")
        }
    }

    fun failed(errorType: String) {
        if (failed) return
        failed = true
        accrue()
        emit(
            ReaderDetailAction.LOAD_FAILED,
            mapOf(
                "phase" to phase,
                "error_code" to errorType,
                "elapsed_ms" to activeMs,
            ),
        )
    }

    fun settingsChanged(target: ReaderSettings, restoreRequired: Boolean, context: Map<String, Any>): String {
        accrue()
        pending?.let { finish(it, "superseded", "newer_settings") }
        val apply = Apply(Uuid.random().toString(), target, activeMs, restoreRequired, context)
        pending = apply
        pendingId = apply.id
        return apply.id
    }

    fun rendered(
        sessionId: String,
        settings: ReaderSettings,
        foreground: Boolean,
        restoreResult: String,
        contentsVisible: Boolean,
    ): Boolean {
        if (!foreground) return false
        accrue()
        bodyReady = true
        val first = contentsVisible && shownSession != sessionId
        if (first) {
            emit(
                ReaderDetailAction.CONTENTS_SHOWN,
                mapOf(
                    "loading_duration_ms" to if (shownSession == null) activeMs else 0L,
                    "show_trigger" to if (shownSession == null) "initial_load" else "foreground_resume",
                    "had_loading_delay" to delayed,
                ),
            )
            shownSession = sessionId
        }
        pending?.takeIf { it.target == settings }?.let { finish(it, "applied", null, restoreResult) }
        return first
    }

    fun exited() {
        accrue()
        pending?.let { finish(it, "cancelled", "reader_exit") }
    }

    private fun finish(apply: Apply, result: String, error: String?, restoreResult: String = "failed") {
        pending = null
        pendingId = null
        emit(
            ReaderDetailAction.SETTINGS_APPLY_RESULT,
            buildMap {
                putAll(apply.context)
                putAll(snapshot(apply.target).mapKeys { (key, _) -> "target_$key" })
                put("settings_change_id", apply.id)
                put("result", result)
                put("apply_duration_ms", (activeMs - apply.started).coerceAtLeast(0))
                put(
                    "position_restore_result",
                    when {
                        !apply.restoreRequired -> "not_required"
                        result == "applied" -> restoreResult
                        result == "superseded" -> "superseded"
                        else -> "failed"
                    },
                )
                error?.let { put("error_code", it) }
            },
        )
    }

    private data class Apply(
        val id: String,
        val target: ReaderSettings,
        val started: Long,
        val restoreRequired: Boolean,
        val context: Map<String, Any>,
    )
}
