package com.yeobaek.data.model

data class AiParticipantModel(
    val aiParticipantId: Long,
    val name: String,
    val profileImageUrl: String?,
)

data class InvitableAiPersona(
    val personaId: Long,
    val name: String,
    val profileImageUrl: String?,
)
