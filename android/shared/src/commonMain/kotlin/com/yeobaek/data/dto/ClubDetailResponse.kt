package com.yeobaek.data.dto

import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.GroupDetailModel
import com.yeobaek.data.model.MemberModel
import kotlinx.serialization.Serializable

@Serializable
data class ClubDetailResponse(
    val book: BookSummary,
    val clubId: Long,
    val joinCode: String,
    val members: List<ClubParticipant>,
    val myProgress: MyProgress?,
    val name: String,
)

fun ClubDetailResponse.toModel(): GroupDetailModel {
    val clubMembers = mutableListOf<MemberModel>()
    val aiParticipants = mutableListOf<AiParticipantModel>()
    for (participant in members) {
        when (participant.type) {
            ClubParticipant.Type.MEMBER -> clubMembers += MemberModel(
                id = requireNotNull(participant.memberId),
                mine = participant.mine,
                nickname = participant.nickname,
                blocked = participant.blocked,
            )

            ClubParticipant.Type.AI -> aiParticipants += AiParticipantModel(
                aiParticipantId = requireNotNull(participant.aiParticipantId),
                name = participant.nickname,
                profileImageUrl = participant.profileImageUrl,
            )
        }
    }
    return GroupDetailModel(
        book = book.toModel(),
        groupId = clubId,
        joinCode = joinCode,
        members = clubMembers,
        myProgress = myProgress?.toModel(),
        name = name,
        aiParticipants = aiParticipants,
    )
}
