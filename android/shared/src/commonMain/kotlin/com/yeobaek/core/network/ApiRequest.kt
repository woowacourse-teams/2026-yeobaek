package com.yeobaek.core.network

import de.jensklingenberg.ktorfit.Response
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun <T> apiCall(request: suspend () -> T): T = try {
    request()
} catch (exception: CancellationException) {
    throw exception
} catch (exception: Exception) {
    currentCoroutineContext().ensureActive()
    throw exception.asApiFailure()
}

internal suspend fun <T> requestApi(request: suspend () -> Response<T>): Response<T> = apiCall {
    request().also { response ->
        if (!response.isSuccessful) throw httpApiFailure(response.status.value, response.raw().bodyAsText())
    }
}

internal suspend fun <T : Any> requestApiBody(request: suspend () -> Response<T>): T = apiCall {
    val response = requestApi(request)
    response.body() ?: throw ApiException(ApiFailureKind.INVALID_RESPONSE, response.status.value)
}
