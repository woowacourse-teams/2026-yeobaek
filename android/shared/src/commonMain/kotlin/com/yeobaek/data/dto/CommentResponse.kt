package com.yeobaek.data.dto

import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentWriterType
import kotlinx.serialization.Serializable

@Serializable
data class CommentResponse(
    val commentId: Long,
    val memberId: Long?,
    val nickname: String,
    val content: String,
    val createdAt: String,
    val updatedAt: String?,
    val mine: Boolean,
    val likeCount: Long = 0,
    val likedByMe: Boolean = false,
    val writerType: CommentWriterType = CommentWriterType.MEMBER,
    val aiParticipantId: Long? = null,
    val profileImageUrl: String? = null,
    val questionTargetAiParticipantId: Long? = null,
    val questionTargetName: String? = null,
    val aiReplyStatus: AiReplyStatus? = null,
)

fun CommentResponse.toModel(): CommentModel =
    CommentModel(
        commentId = commentId,
        memberId = memberId,
        nickname = nickname,
        content = content,
        createdAt = createdAt,
        updatedAt = updatedAt,
        mine = mine,
        likeCount = likeCount,
        likedByMe = likedByMe,
        writerType = writerType,
        aiParticipantId = aiParticipantId,
        profileImageUrl = profileImageUrl,
        questionTargetAiParticipantId = questionTargetAiParticipantId,
        questionTargetName = questionTargetName,
        aiReplyStatus = aiReplyStatus,
    )
