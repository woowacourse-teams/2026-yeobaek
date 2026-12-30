package com.yeobaek.feature.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.data.model.AiReplyLookupResult
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.feature.reader.model.CommentUiModel
import com.yeobaek.feature.reader.model.toUiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class ReaderAiReplyRequests(
    private val scope: CoroutineScope,
    private val fetch: suspend (Long, Long) -> AiReplyLookupResult,
    private val onResult: (Long, Long, AiReplyLookupResult) -> Unit,
) {
    private val requests = mutableMapOf<Long, Request>()
    var waitingQuestionIds by mutableStateOf<Set<Long>>(emptySet())
        private set

    fun start(clubId: Long, sentenceId: Long, questionId: Long) {
        if (questionId in requests) return
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = try {
                    withTimeoutOrNull(12_000) { fetch(clubId, questionId) }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    null
                }
                ensureActive()
                if (result != null && result != AiReplyLookupResult.NoReplyYet) onResult(sentenceId, questionId, result)
            } finally {
                if (requests[questionId]?.job === coroutineContext[Job]) {
                    requests.remove(questionId)
                    waitingQuestionIds = requests.keys.toSet()
                }
            }
        }
        requests[questionId] = Request(sentenceId, job)
        waitingQuestionIds = requests.keys.toSet()
        job.start()
    }

    fun cancelSentence(sentenceId: Long) {
        requests.filterValues { it.sentenceId == sentenceId }.keys.forEach { requests.remove(it)?.job?.cancel() }
        waitingQuestionIds = requests.keys.toSet()
    }

    fun cancelAll() {
        val cancelled = requests.values.toList()
        requests.clear()
        waitingQuestionIds = emptySet()
        cancelled.forEach { it.job.cancel() }
    }

    private data class Request(val sentenceId: Long, val job: Job)
}

internal fun List<CommentUiModel>.withAiReplyResult(
    questionId: Long,
    result: AiReplyLookupResult,
): List<CommentUiModel> {
    val question = firstOrNull { it.commentId == questionId } ?: return this
    if (question.aiReplyStatus == AiReplyStatus.CANCELLED) return this
    return when (result) {
        is AiReplyLookupResult.Published -> {
            val answered = map { comment ->
                if (comment.commentId == questionId) comment.copy(aiReplyStatus = AiReplyStatus.SUCCEEDED) else comment
            }
            if (answered.any { it.commentId == result.reply.commentId }) {
                answered
            } else {
                (answered + result.reply.toUiModel()).sortedBy { it.createdAt }
            }
        }

        is AiReplyLookupResult.Finished -> {
            if (question.aiReplyStatus == AiReplyStatus.SUCCEEDED && result.status != AiReplyStatus.CANCELLED) {
                this
            } else {
                map { if (it.commentId == questionId) it.copy(aiReplyStatus = result.status) else it }
            }
        }

        AiReplyLookupResult.NoReplyYet -> this
    }
}
