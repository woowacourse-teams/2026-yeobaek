package com.yeobaek.core.analytics

import com.yeobaek.core.readingprogress.ReadingProgress
import com.yeobaek.core.readingprogress.ReadingProgressKey
import com.yeobaek.core.readingprogress.ReadingProgressSyncReason
import com.yeobaek.core.readingprogress.ReadingSpace

enum class ReaderSessionStart(
    val value: String,
) {
    NORMAL("normal"),
    FOREGROUND("foreground"),
}

enum class ReaderSessionEnd(
    val value: String,
) {
    BACK("back"),
    BACKGROUND("background"),
}

data class ReaderOpened(
    val groupId: Long,
    val bookTitle: String? = null,
) : AnalyticsEvent {
    override val name = "reader_opened"
    override val properties = buildMap {
        put(KEY_GROUP_ID, groupId)
        bookTitle?.takeIf(String::isNotBlank)?.let { put(KEY_BOOK_TITLE, it) }
    }
}

data class ReaderLoaded(
    val bookId: Long,
    val bookTitle: String,
    val progress: Float,
    val startedBy: ReaderSessionStart,
    val readingSessionId: String,
) : AnalyticsEvent {
    override val name = "reader_loaded"
    override val properties = buildMap {
        put(KEY_BOOK_ID, bookId)
        bookTitle.takeIf(String::isNotBlank)?.let { put(KEY_BOOK_TITLE, it) }
        put(KEY_PROGRESS, progress)
        put(KEY_STARTED_BY, startedBy.value)
        put(KEY_READING_SESSION_ID, readingSessionId)
    }
}

data class ReaderClosed(
    val bookId: Long,
    val progress: Float,
    val durationSeconds: Long,
    val passagesRead: Int,
    val passagesSeeked: Int,
    val commentsWritten: Int,
    val commentSheetsOpened: Int,
    val commentCollectionsOpened: Int,
    val newCommentBadgeShown: Boolean,
    val endedBy: ReaderSessionEnd,
    val readingSessionId: String,
) : AnalyticsEvent {
    override val name = "reader_closed"
    override val properties = mapOf(
        KEY_BOOK_ID to bookId,
        KEY_PROGRESS to progress,
        KEY_DURATION_SECONDS to durationSeconds,
        KEY_PASSAGES_READ to passagesRead,
        KEY_PASSAGES_SEEKED to passagesSeeked,
        KEY_COMMENTS_WRITTEN to commentsWritten,
        KEY_COMMENT_SHEETS_OPENED to commentSheetsOpened,
        KEY_COMMENT_COLLECTIONS_OPENED to commentCollectionsOpened,
        KEY_NEW_COMMENT_BADGE_SHOWN to newCommentBadgeShown,
        KEY_ENDED_BY to endedBy.value,
        KEY_READING_SESSION_ID to readingSessionId,
    )
}

data class ProgressSeeked(
    val bookId: Long,
    val fromProgress: Float,
    val toProgress: Float,
) : AnalyticsEvent {
    override val name = "progress_seeked"
    override val properties = mapOf(
        KEY_BOOK_ID to bookId,
        KEY_FROM_PROGRESS to fromProgress,
        KEY_TO_PROGRESS to toProgress,
    )
}

data class TableOfContentsOpened(
    val bookId: Long?,
    val details: Map<String, Any> = emptyMap(),
) : AnalyticsEvent {
    override val name = "table_of_contents_opened"
    override val properties = buildMap {
        bookId?.let { put(KEY_BOOK_ID, it) }
        putAll(details)
    }
}

data class ChapterSelected(
    val bookId: Long?,
    val chapterSequence: Int,
    val details: Map<String, Any> = emptyMap(),
) : AnalyticsEvent {
    override val name = "chapter_selected"
    override val properties = buildMap {
        bookId?.let { put(KEY_BOOK_ID, it) }
        put(KEY_CHAPTER_SEQUENCE, chapterSequence)
        putAll(details)
    }
}

data class TableOfContentsClosed(
    val bookId: Long?,
    val chapterSelected: Boolean,
    val details: Map<String, Any> = emptyMap(),
) : AnalyticsEvent {
    override val name = "table_of_contents_closed"
    override val properties = buildMap {
        bookId?.let { put(KEY_BOOK_ID, it) }
        put("chapter_selected", chapterSelected)
        putAll(details)
    }
}

data object TextSettingOpened : AnalyticsEvent {
    override val name = "text_setting_opened"
    override val properties = emptyMap<String, Any>()
}

data class TextSettingClosed(
    val bookId: Long?,
    val fontSizeChanged: Boolean,
    val details: Map<String, Any> = emptyMap(),
) : AnalyticsEvent {
    override val name = "text_setting_closed"
    override val properties = buildMap {
        bookId?.let { put(KEY_BOOK_ID, it) }
        put("font_size_changed", fontSizeChanged)
        putAll(details)
    }
}

data class FontSizeChanged(
    val fromFontSize: Int,
    val fontSize: Int,
) : AnalyticsEvent {
    override val name = "font_size_changed"
    override val properties = mapOf(
        KEY_FROM_FONT_SIZE to fromFontSize,
        KEY_FONT_SIZE to fontSize,
    )
}

data class ReaderProgressSaved(
    val bookId: Long?,
    val readingSessionId: String?,
    val passageSequence: Int,
    val storedPassageSequence: Int?,
    val trigger: ReaderSessionEnd,
    val result: EventResult,
    val durationMillis: Long,
) : AnalyticsEvent {
    override val name = "reader_progress_saved"
    override val properties = buildMap {
        bookId?.let { put(KEY_BOOK_ID, it) }
        readingSessionId?.let { put(KEY_READING_SESSION_ID, it) }
        put("passage_sequence", passageSequence)
        storedPassageSequence?.let { put("stored_passage_sequence", it) }
        put("trigger", trigger.value)
        put("result", result.value)
        put("duration_ms", durationMillis)
    }
}

enum class ReaderResumeSource(val value: String) {
    SAVED_PROGRESS("saved_progress"),
    LOCAL_PENDING("local_pending"),
    BOOK_START("book_start"),
    NOTIFICATION("notification"),
    UNKNOWN("unknown"),
}

data class ReadingProgressSyncResult(
    val progress: ReadingProgress,
    val attemptId: String,
    val reason: ReadingProgressSyncReason,
    val result: EventResult,
    val durationMillis: Long,
    val storedPassageSequence: Int?,
    val errorType: String? = null,
    val attemptNumber: Int = 1,
    val willRetry: Boolean = false,
) : AnalyticsEvent {
    override val name = "reader_progress_saved"
    override val properties = progress.key.progressProperties() +
        buildMap {
            put("schema_version", 2)
            put("passage_sequence", progress.passageSequence)
            put("progress_revision", progress.revision)
            put("save_attempt_id", attemptId)
            put("attempt_number", attemptNumber)
            put("will_retry", willRetry)
            put("trigger", reason.name.lowercase())
            put("result", result.value)
            put("duration_ms", durationMillis)
            storedPassageSequence?.let { put("stored_passage_sequence", it) }
            errorType?.let { put("error_type", it) }
        }
}

data class ReadingProgressCheckpointed(
    val key: ReadingProgressKey,
    val passageSequence: Int,
    val revision: Long?,
    val result: EventResult,
) : AnalyticsEvent {
    override val name = "reader_progress_checkpointed"
    override val properties = key.progressProperties() +
        buildMap {
            put("schema_version", 2)
            put("passage_sequence", passageSequence)
            put("result", result.value)
            revision?.let { put("progress_revision", it) }
        }
}

private fun ReadingProgressKey.progressProperties(): Map<String, Any> = mapOf(
    "book_id" to bookId,
    "reading_space" to space.name.lowercase(),
    (if (space == ReadingSpace.GROUP) "group_id" else "public_room_id") to spaceId,
)

data class ReaderProgressRestored(
    val bookId: Long?,
    val readingSessionId: String?,
    val source: ReaderResumeSource,
    val result: EventResult,
    val expectedPassageSequence: Int?,
    val initialPassageSequence: Int?,
    val progressRevision: Long? = null,
) : AnalyticsEvent {
    override val name = "reader_progress_restored"
    override val properties = buildMap {
        bookId?.let { put(KEY_BOOK_ID, it) }
        readingSessionId?.let { put(KEY_READING_SESSION_ID, it) }
        put("resume_source", source.value)
        put("result", result.value)
        expectedPassageSequence?.let { put("expected_passage_sequence", it) }
        initialPassageSequence?.let { put("initial_passage_sequence", it) }
        progressRevision?.let { put("progress_revision", it) }
        put("schema_version", 2)
    }
}

private const val KEY_READING_SESSION_ID = "reading_session_id"
private const val KEY_GROUP_ID = "group_id"
private const val KEY_BOOK_ID = "book_id"
private const val KEY_BOOK_TITLE = "book_title"
private const val KEY_PROGRESS = "progress"
private const val KEY_STARTED_BY = "started_by"
private const val KEY_ENDED_BY = "ended_by"
private const val KEY_DURATION_SECONDS = "duration_seconds"
private const val KEY_PASSAGES_READ = "passages_read"
private const val KEY_PASSAGES_SEEKED = "passages_seeked"
private const val KEY_COMMENTS_WRITTEN = "comments_written"
private const val KEY_COMMENT_SHEETS_OPENED = "comment_sheets_opened"
private const val KEY_COMMENT_COLLECTIONS_OPENED = "comment_collections_opened"
private const val KEY_NEW_COMMENT_BADGE_SHOWN = "new_comment_badge_shown"
private const val KEY_FROM_PROGRESS = "from_progress"
private const val KEY_TO_PROGRESS = "to_progress"
private const val KEY_CHAPTER_SEQUENCE = "chapter_sequence"
private const val KEY_FONT_SIZE = "font_size"
private const val KEY_FROM_FONT_SIZE = "from_font_size"
