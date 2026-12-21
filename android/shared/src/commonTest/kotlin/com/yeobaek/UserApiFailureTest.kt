package com.yeobaek

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.requestApiBody
import com.yeobaek.data.api.createUserApi
import com.yeobaek.data.dto.UserRequest
import de.jensklingenberg.ktorfit.Ktorfit
import de.jensklingenberg.ktorfit.converter.ResponseConverterFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest

class UserApiFailureTest {
    @Test
    fun generatedApiPreservesBusinessCodesAndHandlesNonJsonServerErrors() = runTest {
        for ((status, body) in listOf(
            HttpStatusCode.BadRequest to """{"code":"DUPLICATE_NICKNAME","message":"internal detail"}""",
            HttpStatusCode.ServiceUnavailable to "<html>proxy unavailable</html>",
        )) {
            val client =
                HttpClient(MockEngine { respond(body, status, headersOf("Content-Type", "application/json")) }) {
                    install(ContentNegotiation) { json() }
                }
            try {
                val api = Ktorfit.Builder().baseUrl("https://example.test/").httpClient(client)
                    .converterFactories(ResponseConverterFactory()).build().createUserApi()
                val failure = assertFailsWith<ApiException> { requestApiBody { api.createUser(UserRequest("Reader")) } }
                assertEquals(status.value, failure.statusCode)
                assertEquals(if (status == HttpStatusCode.BadRequest) "DUPLICATE_NICKNAME" else null, failure.code)
                assertEquals(
                    if (status ==
                        HttpStatusCode.BadRequest
                    ) {
                        ApiFailureKind.REJECTED
                    } else {
                        ApiFailureKind.SERVER
                    },
                    failure.kind,
                )
            } finally {
                client.close()
            }
        }
    }
}
