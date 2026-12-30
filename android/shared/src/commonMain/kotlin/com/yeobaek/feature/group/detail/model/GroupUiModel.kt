package com.yeobaek.feature.group.detail.model

import com.yeobaek.data.model.AiParticipantModel

data class GroupUiModel(
    val id: Long = 0,
    val name: String = "",
    val groupCode: String = "XXXXXX",
    val users: List<UserUiModel> = emptyList(),
    val aiParticipants: List<AiParticipantModel> = emptyList(),
)
