package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.analytics.CommentPresentation
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentsModel
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.CommentSubmissionState
import com.yeobaek.feature.reader.error
import com.yeobaek.feature.reader.model.SentenceUiModel
import com.yeobaek.reader.ReaderTestRepositories
import com.yeobaek.reader.commentController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CommentFailureRecoveryTest {
    @Test
    fun restoringInFlightCreationRetainsResultCheckWhenReloadFails() = runTest {
        var failRead = false
        var posts = 0
        val response = CompletableDeferred<CommentModel>()
        val repository = object : CommentRepository by ReaderTestRepositories() {
            override suspend fun getComments(space: CommentSpace, sentenceId: Long): CommentsModel {
                if (failRead) throw ApiException(ApiFailureKind.CONNECTION)
                return CommentsModel(emptyList())
            }
            override suspend fun createComment(
                space: CommentSpace,
                sentenceId: Long,
                content: String,
                questionTargetAiParticipantId: Long?,
            ): CommentModel {
                posts++
                return response.await()
            }
        }
        val saved = SavedStateHandle()
        val sentence = SentenceUiModel(1, 1, "문장", 0)
        val original = commentController(repository, saved)
        original.open(sentence, 1)
        runCurrent()
        original.updateInput("전송 중인 초안")
        original.submit(CommentPresentation.BOTTOM_SHEET)
        original.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertIs<CommentSubmissionState.Submitting>(original.uiState?.submission)

        failRead = true
        val restored =
            commentController(repository, SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) }))
        restored.restore(sentence)
        runCurrent()
        restored.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()

        assertEquals("전송 중인 초안", restored.uiState?.input)
        assertIs<CommentSubmissionState.AwaitingResult>(restored.uiState?.submission)
        assertEquals(ApiRecovery.CHECK_RESULT, restored.uiState?.submission?.error?.recovery)
        assertNotNull(restored.uiState?.loadError)
        assertEquals(1, posts)
    }

    @Test
    fun changingDraftWhileAwaitingResultKeepsTheNewDraftAndBlocksAnotherPost() = runTest {
        val comments = mutableListOf<CommentModel>()
        var posts = 0
        val repository = object : CommentRepository by ReaderTestRepositories() {
            override suspend fun getComments(space: CommentSpace, sentenceId: Long) = CommentsModel(comments.toList())
            override suspend fun createComment(
                space: CommentSpace,
                sentenceId: Long,
                content: String,
                questionTargetAiParticipantId: Long?,
            ): CommentModel {
                posts++
                comments += CommentModel(1, 7, "닉네임", content, "2026-12-08T12:00:00", null, true)
                throw ApiException(ApiFailureKind.TIMEOUT)
            }
        }
        val controller = commentController(repository, SavedStateHandle())
        controller.open(SentenceUiModel(1, 1, "문장", 0), 1)
        runCurrent()
        controller.updateInput("처음 보낸 댓글")
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()

        controller.updateInput("수정한 초안")
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(1, posts)
        assertIs<CommentSubmissionState.AwaitingResult>(controller.uiState?.submission)
        controller.retryLoad()
        runCurrent()

        assertEquals("수정한 초안", controller.uiState?.input)
        assertEquals(CommentSubmissionState.Idle, controller.uiState?.submission)
        assertEquals(listOf("처음 보낸 댓글"), controller.uiState?.comments?.map { it.content })
    }

    @Test
    fun rejectedInputCanOnlyBeSubmittedAgainAfterEditing() = runTest {
        var posts = 0
        var reads = 0
        val pendingRefresh = CompletableDeferred<Unit>()
        val repository = object : CommentRepository by ReaderTestRepositories() {
            override suspend fun getComments(space: CommentSpace, sentenceId: Long): CommentsModel {
                reads++
                if (reads == 2) pendingRefresh.await()
                return CommentsModel(emptyList())
            }
            override suspend fun createComment(
                space: CommentSpace,
                sentenceId: Long,
                content: String,
                questionTargetAiParticipantId: Long?,
            ): CommentModel {
                posts++
                throw ApiException(ApiFailureKind.REJECTED, 400, "INVALID_REQUEST")
            }
        }
        val controller = commentController(repository, SavedStateHandle())
        controller.open(SentenceUiModel(1, 1, "문장", 0), 1)
        runCurrent()
        controller.refresh(1)
        runCurrent()
        controller.updateInput("거절되는 입력")
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(3, reads)
        val error = controller.uiState?.submission?.error
        assertEquals(
            ApiRecovery.EDIT_INPUT,
            assertIs<CommentSubmissionState.Failed>(controller.uiState?.submission).error.recovery,
        )
        controller.retryLoad()
        runCurrent()
        controller.refresh(1)
        runCurrent()
        assertEquals(5, reads)
        assertEquals(error, controller.uiState?.submission?.error)
        assertEquals("거절되는 입력", controller.uiState?.input)
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(1, posts)

        controller.updateInput("다시 입력한 내용")
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(2, posts)
        assertEquals("다시 입력한 내용", controller.uiState?.input)
    }

    @Test
    fun resultCheckOnlyClearsDraftForNewIdenticalCommentsIncludingAfterRestore() = runTest {
        for ((savedOnServer, restore) in listOf(false to false, false to true, true to false, true to true)) {
            val content = "좋아요"
            val comments = mutableListOf(CommentModel(1, 7, "닉네임", content, "2026-12-01T12:00:00", null, true))
            var posts = 0
            val repository = object : CommentRepository by ReaderTestRepositories() {
                override suspend fun getComments(
                    space: CommentSpace,
                    sentenceId: Long,
                ) = CommentsModel(comments.toList())
                override suspend fun createComment(
                    space: CommentSpace,
                    sentenceId: Long,
                    content: String,
                    questionTargetAiParticipantId: Long?,
                ): CommentModel {
                    posts++
                    if (savedOnServer) {
                        comments += CommentModel(2, 7, "닉네임", content, "2026-12-08T12:00:00", null, true)
                    }
                    throw ApiException(ApiFailureKind.TIMEOUT)
                }
            }
            val saved = SavedStateHandle()
            val controller = commentController(repository, saved)
            val sentence = SentenceUiModel(1, 1, "문장", 0)
            controller.open(sentence, 1)
            runCurrent()
            controller.updateInput(content)
            controller.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()
            assertIs<CommentSubmissionState.AwaitingResult>(controller.uiState?.submission)

            val checked = if (restore) {
                val restored = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
                commentController(repository, restored).also { it.restore(sentence) }
            } else {
                controller.also { it.retryLoad() }
            }
            runCurrent()

            assertEquals(
                if (savedOnServer) "" else content,
                checked.uiState?.input,
                "saved=$savedOnServer restore=$restore",
            )
            assertEquals(
                if (savedOnServer) listOf(1L, 2L) else listOf(1L),
                checked.uiState?.comments?.map {
                    it.commentId
                },
            )
            if (savedOnServer) {
                assertEquals(CommentSubmissionState.Idle, checked.uiState?.submission)
            } else {
                assertIs<CommentSubmissionState.AwaitingResult>(checked.uiState?.submission)
            }
            checked.submit(CommentPresentation.BOTTOM_SHEET)
            runCurrent()
            assertEquals(1, posts)
        }
    }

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
            override suspend fun createComment(
                space: CommentSpace,
                sentenceId: Long,
                content: String,
                questionTargetAiParticipantId: Long?,
            ): CommentModel {
                posts++
                comments += CommentModel(1, 7, "닉네임", content, "2026-12-03T12:00:00", null, true)
                throw ApiException(ApiFailureKind.TIMEOUT)
            }
        }
        val controller = commentController(repository, SavedStateHandle())
        controller.open(SentenceUiModel(1, 1, "문장", 0), 1)
        runCurrent()
        controller.updateInput("작성 중인 댓글")
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertIs<CommentSubmissionState.AwaitingResult>(controller.uiState?.submission)
        assertEquals("작성 중인 댓글", controller.uiState?.input)
        controller.submit(CommentPresentation.BOTTOM_SHEET)
        runCurrent()
        assertEquals(1, posts)
        failRead = true
        controller.retryLoad()
        runCurrent()
        assertIs<CommentSubmissionState.AwaitingResult>(controller.uiState?.submission)
        assertNotNull(controller.uiState?.loadError)
        failRead = false
        controller.retryLoad()
        controller.retryLoad()
        runCurrent()
        assertEquals(CommentSubmissionState.Idle, controller.uiState?.submission)
        assertEquals("", controller.uiState?.input)
        assertEquals(1, controller.uiState?.comments?.size)
        assertNull(controller.uiState?.loadError)
        assertFalse(controller.uiState!!.isLoading)
        assertEquals(1, posts)
    }
}
