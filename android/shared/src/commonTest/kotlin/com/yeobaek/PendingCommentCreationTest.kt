package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentsModel
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.CommentSubmissionState
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.reader.ReaderTestRepositories
import com.yeobaek.reader.commentController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PendingCommentCreationTest {
    @Test
    fun successfulReadBeforePendingCreationCompletesCannotEnableResubmission() = runTest {
        var posts = 0
        val firstRequest = CompletableDeferred<Unit>()
        val comments = mutableListOf<CommentModel>()
        val repository = object : CommentRepository by ReaderTestRepositories() {
            override suspend fun getComments(space: CommentSpace, sentenceId: Long) = CommentsModel(comments.toList())
            override suspend fun createComment(
                space: CommentSpace,
                sentenceId: Long,
                content: String,
                questionTargetAiParticipantId: Long?,
            ): CommentModel {
                val id = ++posts
                if (id == 1) firstRequest.await()
                return CommentModel(id.toLong(), 7, "닉네임", content, "2026-12-08T12:00:00", null, true).also {
                    comments += it
                }
            }
        }
        val saved = SavedStateHandle()
        val sentence = SentenceUiModel(1, 1, "문장", 0)
        val original = commentController(repository, saved)
        original.open(sentence, 1)
        runCurrent()
        original.updateInput("동일한 댓글")
        original.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(1, posts)

        val restoredState = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        val restored = commentController(repository, restoredState)
        restored.restore(sentence)
        runCurrent()
        restored.submit(CommentPresentation.BOTTOM_SHEET)
        restored.retryLoad()
        runCurrent()
        restored.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()

        assertEquals(1, posts, "A successful empty list must not unlock a second POST while the first is pending")
        assertEquals("동일한 댓글", restored.uiState?.input)
        assertIs<CommentSubmissionState.AwaitingResult>(restored.uiState?.submission)

        val restoredAgain = commentController(
            repository,
            SavedStateHandle(restoredState.keys().associateWith { restoredState.get<Any?>(it) }),
        )
        restoredAgain.restore(sentence)
        runCurrent()
        restoredAgain.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(1, posts)

        firstRequest.complete(Unit)
        runCurrent()
        restoredAgain.retryLoad()
        runCurrent()

        assertEquals(1, comments.size)
        assertEquals(CommentSubmissionState.Idle, restoredAgain.uiState?.submission)
        assertEquals("", restoredAgain.uiState?.input)
    }
}
