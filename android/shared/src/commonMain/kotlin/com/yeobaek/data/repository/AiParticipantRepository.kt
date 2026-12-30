package com.yeobaek.data.repository

import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.InvitableAiPersona

interface AiParticipantRepository {
    suspend fun getInvitablePersonas(clubId: Long): List<InvitableAiPersona>
    suspend fun invitePersona(clubId: Long, personaId: Long): AiParticipantModel
    suspend fun expelParticipant(clubId: Long, aiParticipantId: Long, deleteComments: Boolean)
}
