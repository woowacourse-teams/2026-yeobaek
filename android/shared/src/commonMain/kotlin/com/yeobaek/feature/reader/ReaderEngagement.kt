package com.yeobaek.feature.reader

import com.yeobaek.core.readersettings.ReaderFont

data class ReaderSurface(
    val dataState: String = "loading",
    val fontReady: Boolean = false,
    val displayedFont: ReaderFont? = null,
    val fontReadFailed: Boolean = false,
    val layoutReady: Boolean = false,
    val hasContents: Boolean = true,
    val settingsVisible: Boolean = false,
    val contentsOverlay: Boolean = false,
    val modalCommentsVisible: Boolean = false,
    val panelVisible: Boolean = false,
    val barsVisible: Boolean = true,
    val orientation: String = "unknown",
    val deviceType: String = "unknown",
    val platform: String = "unknown",
)

internal class ReaderEngagement(private val now: () -> Long) {
    var surface = ReaderSurface()
        private set
    var foreground = false
        private set
    var externalUi = false
        private set
    var contentsShown = false
        private set
    private var updatedAt = now()
    private var foregroundMs = 0L
    private var unobstructedMs = 0L
    private var settingsMs = 0L
    private var commentsMs = 0L
    private var hiddenMs = 0L
    var settingsChanges = 0
    var fontChanges = 0
    var hideCount = 0
    var showCount = 0
    var usedCustomFont = false

    private fun accrue() {
        val at = now()
        val delta = (at - updatedAt).coerceAtLeast(0)
        updatedAt = at
        if (!foreground || externalUi) return
        foregroundMs += delta
        if (surface.settingsVisible) settingsMs += delta
        if (surface.modalCommentsVisible) commentsMs += delta
        if (contentsShown && surface.dataState == "success" && surface.fontReady && surface.layoutReady) {
            if (!surface.settingsVisible &&
                !surface.contentsOverlay &&
                !surface.modalCommentsVisible
            ) {
                unobstructedMs += delta
            }
            if (!surface.barsVisible) hiddenMs += delta
        }
    }

    fun foreground(value: Boolean) {
        accrue()
        foreground = value
    }
    fun externalUi(value: Boolean) {
        accrue()
        externalUi = value
    }
    fun surface(value: ReaderSurface) {
        accrue()
        surface = value
    }
    fun shown() {
        accrue()
        contentsShown = true
    }

    fun newSession() {
        accrue()
        foregroundMs = 0
        unobstructedMs = 0
        settingsMs = 0
        commentsMs = 0
        hiddenMs = 0
        settingsChanges = 0
        fontChanges = 0
        hideCount = 0
        showCount = 0
        usedCustomFont = false
        contentsShown = false
    }

    fun foregroundMillis(): Long {
        accrue()
        return foregroundMs
    }

    fun summary(): Map<String, Any> {
        accrue()
        return mapOf(
            "reader_foreground_seconds" to foregroundMs / 1000.0,
            "reader_unobstructed_seconds" to unobstructedMs / 1000.0,
            "settings_visible_seconds" to settingsMs / 1000.0,
            "comment_sheet_visible_seconds" to commentsMs / 1000.0,
            "bars_hidden_seconds" to hiddenMs / 1000.0,
            "settings_change_count" to settingsChanges,
            "font_change_count" to fontChanges,
            "bars_hide_count" to hideCount,
            "bars_show_count" to showCount,
            "used_custom_font" to usedCustomFont,
        )
    }
}
