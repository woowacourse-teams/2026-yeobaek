package com.yeobaek.reader

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.local.PendingAiQuestionDeletes
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.CommentSheetAnalytics
import com.yeobaek.feature.reader.CommentSheetController
import com.yeobaek.feature.reader.ReadingSessionTracker
import kotlinx.coroutines.test.TestScope

internal fun TestScope.commentController(
    repository: CommentRepository,
    saved: SavedStateHandle,
    deletionStore: PendingAiQuestionDeletes? = null,
) =
    CommentSheetController(
        saved, CommentSpace.Group(2), repository,
        CrashReporter(
            false,
            object : CrashSink {
                override fun log(message: String) = Unit
                override fun setCustomKeys(values: Map<String, Any>) = Unit
                override fun recordException(throwable: Throwable) = Unit
            },
        ),
        backgroundScope,
        { operation, _, _ -> CrashContext(TrackedScreen.READER, operation) },
        { _, _ -> }, {}, { _, _ -> }, { _, _ -> },
        CommentSheetAnalytics({}, ReadingSessionTracker({}), { 11L }, { 1 }, { false }),
        { true }, { false },
        pendingAiQuestionDeletes = deletionStore,
    )
