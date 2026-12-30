package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.asApiFailure
import com.yeobaek.data.local.PendingAiQuestionDeletes
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentWriterType
import com.yeobaek.data.repository.CommentRepository
import com.yeobaek.feature.reader.model.CommentUiModel
import com.yeobaek.feature.reader.model.toUiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

data class AiQuestionRetryUiState(
    val participantIds: Set<Long> = emptySet(),
    val retryingQuestionIds: Set<Long> = emptySet(),
) {
    fun canRetry(comment: CommentUiModel): Boolean =
        comment.isMine &&
            comment.writerType == CommentWriterType.MEMBER &&
            comment.aiReplyStatus == AiReplyStatus.FAILED &&
            comment.questionTargetAiParticipantId in participantIds
}

internal class ReaderAiQuestionRetry(
    private val scope: CoroutineScope,
    private val repository: CommentRepository,
    private val deletionStore: PendingAiQuestionDeletes?,
    private val onFailure: (Exception, CrashOperation, Long) -> Unit,
) {
    var retryingQuestionIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    private val uncertainCreations = mutableMapOf<Long, Set<Long>>()
    private val pendingDeletes = deletionStore?.load().orEmpty().toMutableMap()
    private val replacedIds = pendingDeletes.keys.toMutableSet()
    private val deletingIds = mutableSetOf<Long>()

    fun start(
        group: CommentSpace.Group,
        sentenceId: Long,
        question: CommentUiModel,
        thread: List<CommentUiModel>,
        onRegistered: (CommentUiModel) -> Unit,
        onParticipantMissing: (Long) -> Unit,
    ) {
        val questionId = question.commentId
        val target = question.questionTargetAiParticipantId ?: return
        if (questionId in retryingQuestionIds || questionId in replacedIds) return

        retryingQuestionIds = retryingQuestionIds + questionId
        scope.launch {
            var posted = false
            try {
                val previousIds = uncertainCreations[questionId]
                // If a prior POST had no conclusive response, look for its result before another POST.
                val existing = previousIds?.let { ids ->
                    repository.getComments(group, sentenceId).comments.firstOrNull { comment ->
                        comment.commentId !in ids &&
                            comment.mine &&
                            comment.content == question.content &&
                            comment.questionTargetAiParticipantId == target
                    }
                }
                val replacement = existing ?: run {
                    uncertainCreations[questionId] = previousIds ?: thread.map { it.commentId }.toSet()
                    posted = true
                    repository.createComment(group, sentenceId, question.content, target)
                }
                ensureActive()
                uncertainCreations.remove(questionId)
                replacedIds.add(questionId)
                pendingDeletes[questionId] = sentenceId
                deletionStore?.add(questionId, sentenceId)
                deleteReplacedQuestion(questionId, sentenceId)
                onRegistered(replacement.toUiModel())
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                val failure = exception.asApiFailure()
                if (posted && failure.kind == ApiFailureKind.REJECTED) uncertainCreations.remove(questionId)
                if (failure.code == "AI_PARTICIPANT_NOT_FOUND") onParticipantMissing(target)
                onFailure(exception, CrashOperation.COMMENT_SAVE_FAILED, sentenceId)
            } finally {
                retryingQuestionIds = retryingQuestionIds - questionId
            }
        }
    }

    fun onCommentsLoaded(sentenceId: Long, comments: List<CommentUiModel>): List<CommentUiModel> {
        if (replacedIds.isEmpty()) return comments
        pendingDeletes.filterValues { it == sentenceId }.keys.forEach { questionId ->
            deleteReplacedQuestion(questionId, sentenceId)
        }
        return comments.filterNot { it.commentId in replacedIds }
    }

    private fun deleteReplacedQuestion(questionId: Long, sentenceId: Long) {
        if (!deletingIds.add(questionId)) return
        scope.launch {
            try {
                repository.deleteComment(questionId)
                finishDelete(questionId)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                if (exception.asApiFailure().code == "COMMENT_NOT_FOUND") {
                    finishDelete(questionId)
                } else {
                    onFailure(exception, CrashOperation.COMMENT_DELETE_FAILED, sentenceId)
                }
            } finally {
                deletingIds.remove(questionId)
            }
        }
    }

    private fun finishDelete(questionId: Long) {
        pendingDeletes.remove(questionId)
        deletionStore?.remove(questionId)
    }
}
