package com.yeobaek.core.readerfonts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.CoroutineScope

const val MAX_READER_FONT_BYTES = 20 * 1024 * 1024

enum class ReaderFontProblem { INVALID_FILE, TOO_LARGE, READ_FAILED, SAVE_FAILED, DELETE_FAILED }

class ReaderFontException(val problem: ReaderFontProblem, cause: Throwable? = null) : Exception(problem.name, cause)

class PickedReaderFont(val fileName: String, val bytes: ByteArray)

sealed interface ReaderFontPickResult {
    data class Picked(val file: PickedReaderFont) : ReaderFontPickResult
    data class Failed(val problem: ReaderFontProblem) : ReaderFontPickResult
    data object Cancelled : ReaderFontPickResult
}

interface ReaderFontFiles {
    suspend fun exists(id: String): Boolean
    suspend fun read(id: String): ByteArray?
    suspend fun write(id: String, bytes: ByteArray)
    suspend fun delete(id: String)
    suspend fun loadFamily(id: String, bytes: ByteArray): FontFamily?
    fun sha256(bytes: ByteArray): String
}

@Composable
expect fun rememberReaderFontLibrary(): ReaderFontLibrary

@Composable
expect fun rememberPlatformReaderFontPicker(
    onResult: (ReaderFontPickResult) -> Unit,
    operationScope: CoroutineScope? = null,
): () -> Unit

typealias ReaderFontPickerFactory = @Composable ((ReaderFontPickResult) -> Unit) -> (() -> Unit)
val LocalReaderFontPickerFactory = staticCompositionLocalOf<ReaderFontPickerFactory?> { null }

@Composable
fun rememberReaderFontPicker(
    operationScope: CoroutineScope? = null,
    onResult: (ReaderFontPickResult) -> Unit,
): () -> Unit {
    val factory = LocalReaderFontPickerFactory.current
    return if (factory == null) rememberPlatformReaderFontPicker(onResult, operationScope) else factory(onResult)
}
