package com.yeobaek.feature.reader

import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.feature.reader.model.ChapterUiModel
import kotlin.uuid.Uuid

internal class ReaderNavigationAnalytics(
    private val now: () -> Long,
    private val emit: (ReaderDetailAction, Map<String, Any>) -> Unit,
) {
    private var activeMs = 0L
    private var updatedAt = now()
    private var foreground = false
    private fun activeNow(): Long {
        val at = now()
        if (foreground) activeMs += (at - updatedAt).coerceAtLeast(0)
        updatedAt = at
        return activeMs
    }
    fun foreground(value: Boolean) {
        activeNow()
        foreground = value
    }
    private var tocOpenedAt: Long? = null
    private var navigation: Navigation? = null
    private val shownTitles = mutableSetOf<Pair<String, Long>>()

    fun tocOpened(chapter: Int?, count: Int): Map<String, Any> {
        tocOpenedAt = activeNow()
        return buildMap {
            put("chapter_count", count)
            chapter?.let { put("current_chapter_sequence", it) }
        }
    }

    fun tocClosed(reason: String): Map<String, Any> {
        val started = tocOpenedAt
        tocOpenedAt = null
        return buildMap {
            put("close_reason", reason)
            started?.let { put("visible_duration_ms", activeNow() - it) }
        }
    }

    fun selected(chapter: ChapterUiModel, fromChapter: Int?): Map<String, Any> {
        navigation?.let { finish("superseded", "newer_navigation") }
        val selected = Navigation(Uuid.random().toString(), chapter.startPassageSequence, chapter.sequence, activeNow())
        navigation = selected
        return buildMap {
            put("navigation_id", selected.id)
            put("target_passage_sequence", selected.target)
            put("target_chapter_sequence", chapter.sequence)
            put("is_same_chapter", chapter.sequence == fromChapter)
            fromChapter?.let { put("from_chapter_sequence", it) }
        }
    }

    fun reached(sequence: Int) {
        if (navigation?.target == sequence) finish("success", null)
    }
    fun failed() {
        finish("failed", "target_not_found")
    }
    fun superseded() {
        finish("superseded", "other_seek")
    }
    fun exited() {
        finish("cancelled", "reader_exit")
    }

    private fun finish(result: String, error: String?) {
        val operation = navigation ?: return
        navigation = null
        emit(
            ReaderDetailAction.CHAPTER_NAVIGATION_RESULT,
            buildMap {
                put("navigation_id", operation.id)
                put("target_passage_sequence", operation.target)
                put("target_chapter_sequence", operation.chapter)
                put("result", result)
                put("duration_ms", activeNow() - operation.started)
                error?.let { put("error_code", it) }
            },
        )
    }

    fun titleShown(sessionId: String, chapter: ChapterUiModel) {
        if (!shownTitles.add(sessionId to chapter.chapterId)) return
        emit(
            ReaderDetailAction.CHAPTER_TITLE_SHOWN,
            mapOf(
                "chapter_id" to chapter.chapterId,
                "chapter_sequence" to chapter.sequence,
            ),
        )
    }

    private data class Navigation(val id: String, val target: Int, val chapter: Int, val started: Long)
}
