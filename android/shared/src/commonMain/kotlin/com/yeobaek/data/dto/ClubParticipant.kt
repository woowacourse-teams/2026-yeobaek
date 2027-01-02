package com.yeobaek.data.dto

import kotlinx.serialization.Serializable

@Serializable
data class ClubParticipant(
    val memberId: Int?,
    val mine: Boolean,
    val nickname: String,
    val blocked: Boolean,
    val type: Type = Type.MEMBER,
    val aiParticipantId: Long? = null,
    val profileImageUrl: String? = null,
) {
    @Serializable
    enum class Type {
        MEMBER,
        AI,
    }
}
