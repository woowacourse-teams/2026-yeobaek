package com.yeobaek.data.model

import kotlinx.serialization.Serializable

data class CommentModel(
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

@Serializable
enum class CommentWriterType {
    MEMBER,
    AI,
}

@Serializable
enum class AiReplyStatus {
    PENDING,
    SUCCEEDED,
    FAILED,
    REJECTED,
    CANCELLED,
}
