package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.asApiFailure
import com.yeobaek.data.local.AiQuestionRetryStore
import com.yeobaek.data.local.PendingAiQuestionRegistration
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentModel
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
    private val retryStore: AiQuestionRetryStore?,
    private val onFailure: (Exception, CrashOperation, Long) -> Unit,
) {
    var retryingQuestionIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    private val uncertainCreations = mutableMapOf<Long, PendingAiQuestionRegistration>()
    private val pendingDeletes = retryStore?.pendingDeletes().orEmpty().toMutableMap()
    private val replacedIds = pendingDeletes.keys.toMutableSet()
    private val deletingIds = mutableSetOf<Long>()

    fun start(
        group: CommentSpace.Group,
        sentenceId: Long,
        question: CommentUiModel,
        thread: List<CommentUiModel>,
        onRegistered: (replacement: CommentUiModel, newlyRegistered: Boolean) -> Unit,
        onParticipantMissing: (Long) -> Unit,
    ) {
        val questionId = question.commentId
        val target = question.questionTargetAiParticipantId ?: return
        if (questionId in retryingQuestionIds || questionId in replacedIds) return

        retryingQuestionIds = retryingQuestionIds + questionId
        scope.launch {
            var posted = false
            try {
                val previous = retryStore?.pendingRegistration(questionId) ?: uncertainCreations[questionId]
                val submittedContent = previous?.content ?: question.content
                val submittedTarget = previous?.targetAiParticipantId ?: target
                // The original question may have been edited since the previous POST.
                val refreshedComments = previous?.let { repository.getComments(group, sentenceId).comments }
                val existing = refreshedComments?.firstOrNull { comment ->
                    comment.commentId != questionId &&
                        comment.commentId !in previous.commentIds &&
                        comment.mine &&
                        comment.content == submittedContent &&
                        comment.questionTargetAiParticipantId == submittedTarget
                }
                val replacement = existing ?: run {
                    val commentIds = refreshedComments?.map(CommentModel::commentId) ?: thread.map { it.commentId }
                    val registration = PendingAiQuestionRegistration(
                        commentIds = commentIds.toSet() + questionId,
                        content = question.content,
                        targetAiParticipantId = target,
                    )
                    if (retryStore == null) {
                        uncertainCreations[questionId] = registration
                    } else {
                        retryStore.recordRegistration(questionId, registration)
                    }
                    posted = true
                    repository.createComment(group, sentenceId, question.content, target)
                }
                ensureActive()
                retryStore?.queueDelete(questionId, sentenceId)
                clearRegistration(questionId)
                replacedIds.add(questionId)
                pendingDeletes[questionId] = sentenceId
                deleteReplacedQuestion(questionId, sentenceId)
                onRegistered(replacement.toUiModel(), existing == null)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                val failure = exception.asApiFailure()
                if (posted && failure.kind == ApiFailureKind.REJECTED) clearRegistration(questionId)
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
        retryStore?.finishDelete(questionId)
    }

    private fun clearRegistration(questionId: Long) {
        uncertainCreations.remove(questionId)
        retryStore?.clearRegistration(questionId)
    }
}
