package com.yeobaek.data.api

import com.yeobaek.data.dto.AiParticipantResponse
import com.yeobaek.data.dto.InvitableAiPersonaResponse
import com.yeobaek.data.dto.InviteAiPersonaRequest
import de.jensklingenberg.ktorfit.Response
import de.jensklingenberg.ktorfit.http.Body
import de.jensklingenberg.ktorfit.http.DELETE
import de.jensklingenberg.ktorfit.http.GET
import de.jensklingenberg.ktorfit.http.Headers
import de.jensklingenberg.ktorfit.http.POST
import de.jensklingenberg.ktorfit.http.Path
import de.jensklingenberg.ktorfit.http.Query

interface AiParticipantApi {
    @GET("api/clubs/{clubId}/ai-personas/invitable")
    suspend fun getInvitablePersonas(@Path("clubId") clubId: Long): Response<List<InvitableAiPersonaResponse>>

    @Headers("Content-Type: application/json")
    @POST("api/clubs/{clubId}/ai-participants")
    suspend fun invitePersona(
        @Path("clubId") clubId: Long,
        @Body request: InviteAiPersonaRequest,
    ): Response<AiParticipantResponse>

    @DELETE("api/clubs/{clubId}/ai-participants/{aiParticipantId}")
    suspend fun expelParticipant(
        @Path("clubId") clubId: Long,
        @Path("aiParticipantId") aiParticipantId: Long,
        @Query("deleteComments") deleteComments: Boolean,
    ): Response<Unit>
}
