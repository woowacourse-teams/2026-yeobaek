package com.yeobaek

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.apiCall
import com.yeobaek.core.network.httpApiFailure
import com.yeobaek.core.network.requestApi
import de.jensklingenberg.ktorfit.Response
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException

class ApiFailureTest {
    @Test
    fun errorCodesDistinguishDifferentFailuresWithTheSameStatus() {
        for (code in listOf("INVALID_REQUEST", "DUPLICATE_NICKNAME", "JOIN_CODE_NOT_FOUND", "UNKNOWN_FUTURE_CODE")) {
            val failure = httpApiFailure(400, """{"code":"$code","message":"private detail"}""")
            assertEquals(ApiFailureKind.REJECTED, failure.kind)
            assertEquals(code, failure.code)
            assertFalse(failure.message.orEmpty().contains("private detail"))
        }
    }

    @Test
    fun malformedAndEmptyErrorBodiesPreserveTheHttpStatus() {
        for (body in listOf("", "<html>proxy error</html>", "{}", "[]")) {
            val failure = httpApiFailure(503, body)
            assertEquals(ApiFailureKind.SERVER, failure.kind)
            assertEquals(503, failure.statusCode)
            assertEquals(null, failure.code)
        }
    }

    @Test
    fun requestChecksStatusAndAcceptsEmptySuccessfulResponses() = runTest {
        for (status in listOf(HttpStatusCode.NoContent, HttpStatusCode.ServiceUnavailable)) {
            val client = HttpClient(MockEngine { respond("", status) })
            try {
                val raw = client.get("https://example.test/")
                if (status == HttpStatusCode.NoContent) {
                    val response = Response.success<Unit>(null, raw)
                    assertSame(response, requestApi { response })
                } else {
                    val failure = assertFailsWith<ApiException> { requestApi { Response.error<Unit>("", raw) } }
                    assertEquals(ApiFailureKind.SERVER, failure.kind)
                }
            } finally {
                client.close()
            }
        }
    }

    @Test
    fun connectionFailureIsTypedAndCancellationIsNeverConverted() = runTest {
        assertEquals(ApiFailureKind.CONNECTION, assertFailsWith<ApiException> { apiCall { throw IOException() } }.kind)
        val cancelled = CancellationException("cancelled request")
        assertSame(cancelled, assertFailsWith<CancellationException> { apiCall { throw cancelled } })
    }
}
