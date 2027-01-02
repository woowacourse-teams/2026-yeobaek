package com.yeobaek

import com.yeobaek.data.api.createAiParticipantApi
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.InvitableAiPersona
import com.yeobaek.data.repositoryImpl.remote.AiParticipantRepositoryImpl
import de.jensklingenberg.ktorfit.Ktorfit
import de.jensklingenberg.ktorfit.converter.ResponseConverterFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class AiParticipantRepositoryTest {
    @Test
    fun loadsInvitablePersonasWithTheirCatalogIdsAndImages() = runTest {
        withRepository({ request ->
            assertEquals(HttpMethod.Get, request.method)
            assertEquals("/api/clubs/7/ai-personas/invitable", request.url.encodedPath)
            respond(
                """[{"personaId":3,"name":"설록 홈즈","profileImageUrl":"https://example.test/holmes"},
                {"personaId":4,"name":"존 왓슨","profileImageUrl":null}]""",
                HttpStatusCode.OK,
                headersOf("Content-Type", "application/json"),
            )
        }) { repository ->
            assertEquals(
                listOf(
                    InvitableAiPersona(3, "설록 홈즈", "https://example.test/holmes"),
                    InvitableAiPersona(4, "존 왓슨", null),
                ),
                repository.getInvitablePersonas(7),
            )
        }
    }

    @Test
    fun invitesByPersonaIdAndReturnsTheClubParticipationId() = runTest {
        withRepository({ request ->
            assertEquals(HttpMethod.Post, request.method)
            assertEquals("/api/clubs/7/ai-participants", request.url.encodedPath)
            assertEquals(
                Json.parseToJsonElement("""{"personaId":3}"""),
                Json.parseToJsonElement((request.body as TextContent).text),
            )
            respond(
                """{"aiParticipantId":12,"personaId":3,"name":"설록 홈즈","profileImageUrl":null}""",
                HttpStatusCode.Created,
                headersOf("Content-Type", "application/json"),
            )
        }) { repository ->
            assertEquals(AiParticipantModel(12, "설록 홈즈", null), repository.invitePersona(7, 3))
        }
    }

    @Test
    fun expelsByParticipationIdWithAnExplicitDeletionOptionAndAcceptsEmpty204() = runTest {
        val options = mutableListOf<String>()
        withRepository({ request ->
            assertEquals(HttpMethod.Delete, request.method)
            assertEquals("/api/clubs/7/ai-participants/12", request.url.encodedPath)
            options += requireNotNull(request.url.parameters["deleteComments"])
            respond("", HttpStatusCode.NoContent)
        }) { repository ->
            repository.expelParticipant(7, 12, deleteComments = false)
            repository.expelParticipant(7, 12, deleteComments = true)
        }
        assertEquals(listOf("false", "true"), options)
    }

    private suspend fun withRepository(
        handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
        block: suspend (AiParticipantRepositoryImpl) -> Unit,
    ) {
        val client = HttpClient(MockEngine(handler)) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        try {
            val api = Ktorfit.Builder()
                .baseUrl("https://example.test/")
                .httpClient(client)
                .converterFactories(ResponseConverterFactory())
                .build()
                .createAiParticipantApi()
            block(AiParticipantRepositoryImpl(api))
        } finally {
            client.close()
        }
    }
}
