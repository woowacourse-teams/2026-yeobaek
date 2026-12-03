package com.yeobaek.core.network

import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.serialization.JsonConvertException
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

enum class ApiFailureKind { CONNECTION, TIMEOUT, SERVER, REJECTED, INVALID_RESPONSE, UNKNOWN }

open class ApiException(
    val kind: ApiFailureKind,
    open val statusCode: Int? = null,
    open val code: String? = null,
    cause: Throwable? = null,
) : Exception("API failure: kind=$kind status=$statusCode code=$code", cause)

internal fun httpApiFailure(statusCode: Int, body: String): ApiException {
    val code = try {
        val error = Json.parseToJsonElement(body) as? JsonObject
        (error?.get("code") as? JsonPrimitive)?.content
    } catch (_: SerializationException) {
        null
    }
    return ApiException(
        kind = when {
            statusCode == 408 -> ApiFailureKind.TIMEOUT
            statusCode >= 500 -> ApiFailureKind.SERVER
            else -> ApiFailureKind.REJECTED
        },
        statusCode = statusCode,
        code = code,
    )
}

fun Throwable.asApiFailure(): ApiException = when (this) {
    is CancellationException -> throw this

    is ApiException -> this

    is HttpRequestTimeoutException, is ConnectTimeoutException, is SocketTimeoutException ->
        ApiException(ApiFailureKind.TIMEOUT, cause = this)

    is IOException -> ApiException(ApiFailureKind.CONNECTION, cause = this)

    is SerializationException, is JsonConvertException -> ApiException(ApiFailureKind.INVALID_RESPONSE, cause = this)

    else -> ApiException(ApiFailureKind.UNKNOWN, cause = this)
}
