package com.yeobaek.core.readerfonts

import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
actual fun rememberPlatformReaderFontPicker(
    onResult: (ReaderFontPickResult) -> Unit,
    operationScope: CoroutineScope?,
): () -> Unit {
    val context = LocalContext.current
    val compositionScope = rememberCoroutineScope()
    val scope = operationScope ?: compositionScope
    val callback by rememberUpdatedState(onResult)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            callback(ReaderFontPickResult.Cancelled)
        } else {
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    try {
                        val resolver = context.contentResolver
                        val name =
                            resolver.query(
                                uri,
                                arrayOf(OpenableColumns.DISPLAY_NAME),
                                null,
                                null,
                                null,
                            )?.use { cursor ->
                                if (cursor.moveToFirst()) cursor.getString(0) else null
                            } ?: uri.lastPathSegment.orEmpty()
                        val bytes = resolver.openInputStream(uri)?.use { input ->
                            val output = ByteArrayOutputStream()
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = input.read(buffer)
                                if (count < 0) break
                                if (output.size() + count >
                                    MAX_READER_FONT_BYTES
                                ) {
                                    throw ReaderFontException(ReaderFontProblem.TOO_LARGE)
                                }
                                output.write(buffer, 0, count)
                            }
                            output.toByteArray()
                        } ?: throw ReaderFontException(ReaderFontProblem.READ_FAILED)
                        ReaderFontPickResult.Picked(PickedReaderFont(name, bytes))
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: ReaderFontException) {
                        ReaderFontPickResult.Failed(failure.problem)
                    } catch (_: Exception) {
                        ReaderFontPickResult.Failed(ReaderFontProblem.READ_FAILED)
                    }
                }
                callback(result)
            }
        }
    }
    return { launcher.launch(arrayOf("*/*")) }
}
