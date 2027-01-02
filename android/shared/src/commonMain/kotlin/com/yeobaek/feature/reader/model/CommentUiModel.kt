package com.yeobaek.feature.reader.model

import com.yeobaek.data.model.AiReplyStatus
import com.yeobaek.data.model.CommentModel
import com.yeobaek.data.model.CommentWriterType

data class CommentUiModel(
    val commentId: Long,
    val memberId: Long?,
    val nickname: String,
    val content: String,
    val createdAt: String,
    val updatedAt: String?,
    val isMine: Boolean,
    val likeCount: Long = 0,
    val likedByMe: Boolean = false,
    val isLikePending: Boolean = false,
    val writerType: CommentWriterType = CommentWriterType.MEMBER,
    val aiParticipantId: Long? = null,
    val profileImageUrl: String? = null,
    val questionTargetAiParticipantId: Long? = null,
    val questionTargetName: String? = null,
    val aiReplyStatus: AiReplyStatus? = null,
) {
    val displayCreatedAt: String
        get() = createdAt.toDisplayDateTime()
}

private val DATE_TIME_PATTERN = Regex("""^(\d{4})-(\d{2})-(\d{2})(?:T(\d{2}):(\d{2}))?""")

private fun String.toDisplayDateTime(): String {
    val match = DATE_TIME_PATTERN.find(this) ?: return this
    val (year, month, day, hour, minute) = match.destructured
    val date = "$year.$month.$day"
    return if (hour.isEmpty()) date else "$date  $hour:$minute"
}

fun CommentModel.toUiModel(): CommentUiModel =
    CommentUiModel(
        commentId = commentId,
        memberId = memberId,
        nickname = nickname,
        content = content,
        createdAt = createdAt,
        updatedAt = updatedAt,
        isMine = mine,
        likeCount = likeCount,
        likedByMe = likedByMe,
        writerType = writerType,
        aiParticipantId = aiParticipantId,
        profileImageUrl = profileImageUrl,
        questionTargetAiParticipantId = questionTargetAiParticipantId,
        questionTargetName = questionTargetName,
        aiReplyStatus = aiReplyStatus,
    )

fun CommentUiModel.toggleLikeOptimistically(): CommentUiModel = copy(
    likeCount = if (likedByMe) (likeCount - 1).coerceAtLeast(0) else likeCount + 1,
    likedByMe = !likedByMe,
    isLikePending = true,
)

fun CommentUiModel.withLikeFrom(other: CommentUiModel): CommentUiModel = copy(
    likeCount = other.likeCount,
    likedByMe = other.likedByMe,
    isLikePending = other.isLikePending,
)
