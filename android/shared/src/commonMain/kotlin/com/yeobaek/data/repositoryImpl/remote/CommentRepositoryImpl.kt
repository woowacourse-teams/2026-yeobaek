package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.apiCall
import com.yeobaek.core.network.requestApi
import com.yeobaek.core.network.requestApiBody
import com.yeobaek.data.api.CommentApi
import com.yeobaek.data.dto.CommentRequest
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.model.AiReplyLookupResult
import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentLikeModel
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentSpace
import com.yeobaek.data.model.CommentedSentenceFilter
import com.yeobaek.data.model.CommentedSentencesModel
import com.yeobaek.data.model.CommentsModel
import com.yeobaek.data.model.NewCommentCountModel
import com.yeobaek.data.repository.CommentRepository
import io.ktor.http.HttpStatusCode

class CommentRepositoryImpl(
    private val commentApi: CommentApi,
) : CommentRepository {
    override suspend fun getComments(
        space: CommentSpace,
        sentenceId: Long,
    ): CommentsModel = requestApiBody {
        when (space) {
            is CommentSpace.Group -> commentApi.getGroupComments(
                clubId = space.groupId,
                sentenceId = sentenceId,
            )

            is CommentSpace.PublicRoom -> commentApi.getPublicRoomComments(
                publicRoomId = space.publicRoomId,
                sentenceId = sentenceId,
            )
        }
    }.toModel()

    override suspend fun createComment(
        space: CommentSpace,
        sentenceId: Long,
        content: String,
        questionTargetAiParticipantId: Long?,
    ): CommentModel {
        require(questionTargetAiParticipantId == null || space is CommentSpace.Group) {
            "An AI question requires a club comment space."
        }
        val request = CommentRequest(
            content = content,
            questionTargetAiParticipantId = questionTargetAiParticipantId,
        )
        return requestApiBody {
            when (space) {
                is CommentSpace.Group -> commentApi.createGroupComment(
                    clubId = space.groupId,
                    sentenceId = sentenceId,
                    request = request,
                )

                is CommentSpace.PublicRoom -> commentApi.createPublicRoomComment(
                    publicRoomId = space.publicRoomId,
                    sentenceId = sentenceId,
                    request = request,
                )
            }
        }.toModel()
    }

    override suspend fun awaitAiReply(clubId: Long, questionCommentId: Long): AiReplyLookupResult = apiCall {
        val response = try {
            requestApi { commentApi.getAiReply(clubId, questionCommentId) }
        } catch (error: ApiException) {
            if (error.statusCode != HttpStatusCode.BadRequest.value) throw error
            val status = when (error.code) {
                "AI_REPLY_FAILED" -> AiReplyStatus.FAILED
                "AI_REPLY_REJECTED" -> AiReplyStatus.REJECTED
                "AI_REPLY_CANCELLED" -> AiReplyStatus.CANCELLED
                else -> throw error
            }
            return@apiCall AiReplyLookupResult.Finished(status)
        }
        if (response.status == HttpStatusCode.NoContent) {
            AiReplyLookupResult.NoReplyYet
        } else {
            val reply = response.body() ?: throw ApiException(ApiFailureKind.INVALID_RESPONSE, response.status.value)
            AiReplyLookupResult.Published(reply.toModel())
        }
    }

    override suspend fun updateComment(
        commentId: Long,
        content: String,
    ): CommentModel = requestApiBody {
        commentApi.updateComment(
            commentId = commentId,
            request = CommentRequest(content = content),
        )
    }.toModel()

    override suspend fun deleteComment(commentId: Long) {
        requestApi { commentApi.deleteComment(commentId = commentId) }
    }

    override suspend fun setCommentLiked(commentId: Long, liked: Boolean): CommentLikeModel = requestApiBody {
        if (liked) commentApi.likeComment(commentId) else commentApi.likeCancelComment(commentId)
    }.toModel()

    override suspend fun reportComment(commentId: Long) {
        requestApi { commentApi.reportComment(commentId = commentId) }
    }

    override suspend fun getNewCommentCount(
        space: CommentSpace,
        currentPassageId: Long,
    ): NewCommentCountModel = requestApiBody {
        when (space) {
            is CommentSpace.Group -> commentApi.getGroupNewCommentCount(
                clubId = space.groupId,
                currentPassageId = currentPassageId,
            )

            is CommentSpace.PublicRoom -> commentApi.getPublicRoomNewCommentCount(
                publicRoomId = space.publicRoomId,
                currentPassageId = currentPassageId,
            )
        }
    }.toModel()

    override suspend fun getCommentedSentences(
        space: CommentSpace,
        currentPassageId: Long,
        filter: CommentedSentenceFilter,
    ): CommentedSentencesModel = requestApiBody {
        when (space) {
            is CommentSpace.Group -> commentApi.getGroupCommentedSentences(
                clubId = space.groupId,
                currentPassageId = currentPassageId,
                filter = filter.name,
            )

            is CommentSpace.PublicRoom -> commentApi.getPublicRoomCommentedSentences(
                publicRoomId = space.publicRoomId,
                currentPassageId = currentPassageId,
                filter = filter.name,
            )
        }
    }.toModel()
}
