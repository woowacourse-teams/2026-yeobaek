package com.yeobaek.data.dto

import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.InvitableAiPersona
import kotlinx.serialization.Serializable

@Serializable
data class InvitableAiPersonaResponse(
    val personaId: Long,
    val name: String,
    val profileImageUrl: String?,
)

@Serializable
data class InviteAiPersonaRequest(val personaId: Long)

@Serializable
data class AiParticipantResponse(
    val aiParticipantId: Long,
    val name: String,
    val profileImageUrl: String?,
)

fun InvitableAiPersonaResponse.toModel() = InvitableAiPersona(personaId, name, profileImageUrl)

fun AiParticipantResponse.toModel() = AiParticipantModel(aiParticipantId, name, profileImageUrl)
