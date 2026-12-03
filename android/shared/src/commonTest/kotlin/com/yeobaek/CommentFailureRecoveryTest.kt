package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentsModel
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.CommentSheetAnalytics
import com.yeobaek.feature.reader.CommentSheetController
import com.yeobaek.feature.reader.ReadingSessionTracker
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.reader.ReaderTestRepositories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CommentFailureRecoveryTest {
    @Test
    fun ambiguousCreationPreservesDraftAndChecksListBeforeAnotherPost() = runTest {
        var posts = 0
        var failRead = false
        val comments = mutableListOf<CommentModel>()
        val repository = object : CommentRepository by ReaderTestRepositories() {
            override suspend fun getComments(space: CommentSpace, sentenceId: Long): CommentsModel {
                if (failRead) throw ApiException(ApiFailureKind.CONNECTION)
                return CommentsModel(comments.toList())
            }
            override suspend fun createComment(space: CommentSpace, sentenceId: Long, content: String): CommentModel {
                posts++
                comments += CommentModel(1, 7, "닉네임", content, "2026-12-03T12:00:00", null, true)
                throw ApiException(ApiFailureKind.TIMEOUT)
            }
        }
        val controller = CommentSheetController(
            SavedStateHandle(), CommentSpace.Group(2), repository,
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
        )
        controller.open(SentenceUiModel(1, 1, "문장", 0), 1)
        runCurrent()
        controller.updateInput("작성 중인 댓글")
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(ApiRecovery.CHECK_RESULT, controller.uiState?.submitRecovery)
        assertEquals("작성 중인 댓글", controller.uiState?.input)
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(1, posts)
        failRead = true
        controller.retryLoad()
        runCurrent()
        assertEquals(ApiRecovery.CHECK_RESULT, controller.uiState?.submitRecovery)
        assertNotNull(controller.uiState?.loadErrorMessage)
        failRead = false
        controller.retryLoad()
        controller.retryLoad()
        runCurrent()
        assertEquals(ApiRecovery.RETRY, controller.uiState?.submitRecovery)
        assertEquals("", controller.uiState?.input)
        assertEquals(1, controller.uiState?.comments?.size)
        assertNull(controller.uiState?.loadErrorMessage)
        assertFalse(controller.uiState!!.isLoading)
        assertEquals(1, posts)
    }
}
