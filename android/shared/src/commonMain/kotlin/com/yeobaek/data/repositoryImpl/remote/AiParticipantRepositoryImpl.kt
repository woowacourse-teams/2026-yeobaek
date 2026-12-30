package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.requestApi
import com.yeobaek.core.network.requestApiBody
import com.yeobaek.data.api.AiParticipantApi
import com.yeobaek.data.dto.InviteAiPersonaRequest
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.repository.AiParticipantRepository

class AiParticipantRepositoryImpl(
    private val api: AiParticipantApi,
) : AiParticipantRepository {
    override suspend fun getInvitablePersonas(clubId: Long) =
        requestApiBody { api.getInvitablePersonas(clubId) }.map { it.toModel() }

    override suspend fun invitePersona(clubId: Long, personaId: Long) =
        requestApiBody { api.invitePersona(clubId, InviteAiPersonaRequest(personaId)) }.toModel()

    override suspend fun expelParticipant(clubId: Long, aiParticipantId: Long, deleteComments: Boolean) {
        requestApi { api.expelParticipant(clubId, aiParticipantId, deleteComments) }
    }
}
