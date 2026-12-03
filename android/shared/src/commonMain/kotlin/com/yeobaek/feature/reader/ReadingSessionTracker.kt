package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.ReaderClosed
import com.yeobaek.core.analytics.ReaderLoaded
import com.yeobaek.core.analytics.ReaderSessionEnd
import com.yeobaek.core.analytics.ReaderSessionStart
import kotlin.math.abs
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.Uuid

/**
 * 리더의 포그라운드 읽기 구간 하나를 세션으로 추적한다.
 *
 * 세션은 뒤로가기와 백그라운드 전환에서만 끝난다. 코멘트 시트를 여는 것은 세션을 끊지 않고 횟수로만 남긴다.
 * 읽은 양은 스크롤로 새로 도달한 구절 수만 센다. 건너뛰기로 이동한 구간은 [passagesSeeked]에 따로 쌓는다.
 */
class ReadingSessionTracker(
    private val trackEvent: (AnalyticsEvent) -> Unit,
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private var startMark by mutableStateOf<TimeMark?>(null)
    private var hasStarted = false
    private var readingSessionId by mutableStateOf("")
    private var bookId = 0L
    private var maxReachedSequence = 0
    private var passagesRead = 0
    private var passagesSeeked = 0
    private var commentSheetsOpened = 0
    private var commentCollectionsOpened = 0
    private var commentsWritten = 0
    private var newCommentBadgeShown = false

    val isActive: Boolean
        get() = startMark != null

    val sessionId: String?
        get() = readingSessionId.takeIf(String::isNotEmpty)

    fun start(
        bookId: Long,
        bookTitle: String,
        readingSequence: Int,
        progress: Float,
    ) {
        if (isActive) return

        val startedBy = if (hasStarted) ReaderSessionStart.FOREGROUND else ReaderSessionStart.NORMAL
        hasStarted = true
        this.bookId = bookId
        maxReachedSequence = readingSequence
        passagesRead = 0
        passagesSeeked = 0
        commentSheetsOpened = 0
        commentCollectionsOpened = 0
        commentsWritten = 0
        newCommentBadgeShown = false
        readingSessionId = Uuid.random().toString()
        startMark = timeSource.markNow()

        trackEvent(
            ReaderLoaded(
                bookId = bookId,
                bookTitle = bookTitle,
                progress = progress,
                startedBy = startedBy,
                readingSessionId = readingSessionId,
            ),
        )
    }

    fun onPassageReached(sequence: Int) {
        if (!isActive || sequence <= maxReachedSequence) return

        passagesRead += sequence - maxReachedSequence
        maxReachedSequence = sequence
    }

    fun onPassageJumped(
        fromSequence: Int,
        toSequence: Int,
    ) {
        if (!isActive) return

        passagesSeeked += abs(toSequence - fromSequence)
        maxReachedSequence = maxOf(maxReachedSequence, toSequence)
    }

    fun onCommentSheetOpened() {
        if (isActive) commentSheetsOpened++
    }

    fun onCommentCollectionOpened() {
        if (isActive) commentCollectionsOpened++
    }

    fun onCommentWritten() {
        if (isActive) commentsWritten++
    }

    fun onNewCommentBadgeShown() {
        if (isActive) newCommentBadgeShown = true
    }

    fun engagementProperties(): Map<String, Any> = mapOf(
        "passages_read" to passagesRead,
        "passages_seeked" to passagesSeeked,
        "comments_written" to commentsWritten,
    )

    fun end(
        progress: Float,
        endedBy: ReaderSessionEnd,
    ) {
        val mark = startMark ?: return
        startMark = null

        trackEvent(
            ReaderClosed(
                bookId = bookId,
                progress = progress,
                durationSeconds = mark.elapsedNow().inWholeSeconds,
                passagesRead = passagesRead,
                passagesSeeked = passagesSeeked,
                commentsWritten = commentsWritten,
                commentSheetsOpened = commentSheetsOpened,
                commentCollectionsOpened = commentCollectionsOpened,
                newCommentBadgeShown = newCommentBadgeShown,
                endedBy = endedBy,
                readingSessionId = readingSessionId,
            ),
        )
    }
}
