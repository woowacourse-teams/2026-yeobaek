package com.yeobaek.core.readerfonts

import android.content.Context
import android.graphics.Typeface
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import com.russhwolf.settings.SharedPreferencesSettings
import com.yeobaek.core.readersettings.ReaderFont
import java.io.DataInputStream
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidReaderFontFiles(
    private val context: Context,
    private val directory: File = File(context.filesDir, "reader-fonts"),
) : ReaderFontFiles {
    private fun file(id: String): File {
        ReaderFont.Added(id)
        return File(directory, "$id.font")
    }

    override suspend fun exists(id: String): Boolean = withContext(Dispatchers.IO) {
        file(id).statOrNull() != null
    }

    override suspend fun read(id: String): ByteArray? = withContext(Dispatchers.IO) {
        val file = file(id)
        val stat = file.statOrNull() ?: return@withContext null
        if (!OsConstants.S_ISREG(stat.st_mode)) throw ReaderFontException(ReaderFontProblem.INVALID_FILE)
        try {
            file.inputStream().use { stream ->
                val size = stream.channel.size()
                if (size == 0L) throw ReaderFontException(ReaderFontProblem.INVALID_FILE)
                if (size > MAX_READER_FONT_BYTES) throw ReaderFontException(ReaderFontProblem.TOO_LARGE)
                ByteArray(size.toInt()).also { DataInputStream(stream).readFully(it) }
            }
        } catch (failure: IOException) {
            throw ReaderFontException(ReaderFontProblem.READ_FAILED, failure)
        } catch (failure: SecurityException) {
            throw ReaderFontException(ReaderFontProblem.READ_FAILED, failure)
        }
    }

    private fun File.statOrNull() = try {
        Os.stat(path)
    } catch (failure: ErrnoException) {
        if (failure.errno != OsConstants.ENOENT) throw ReaderFontException(ReaderFontProblem.READ_FAILED, failure)
        null
    }

    override suspend fun write(id: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        check(directory.isDirectory || directory.mkdirs())
        val destination = file(id)
        val temporary = File.createTempFile("reader-font-", ".tmp", directory)
        try {
            temporary.outputStream().use { stream ->
                stream.write(bytes)
                stream.fd.sync()
            }
            check(temporary.renameTo(destination)) { "Could not save reader font" }
        } finally {
            temporary.delete()
        }
        Unit
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val file = file(id)
        check(!file.exists() || file.delete()) { "Could not delete reader font" }
    }

    override suspend fun loadFamily(id: String, bytes: ByteArray): FontFamily? = withContext(Dispatchers.IO) {
        val temporary = File.createTempFile("reader-font-preview-", ".font", context.cacheDir)
        try {
            temporary.writeBytes(bytes)
            val typeface = try {
                Typeface.createFromFile(temporary)
            } catch (failure: SecurityException) {
                throw ReaderFontException(ReaderFontProblem.READ_FAILED, failure)
            } catch (failure: RuntimeException) {
                if (temporary.statOrNull() == null) throw ReaderFontException(ReaderFontProblem.READ_FAILED, failure)
                return@withContext null
            }
            FontFamily(typeface)
        } finally {
            temporary.delete()
        }
    }

    override fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            (it.toInt() and 255).toString(16).padStart(2, '0')
        }
}

private object ReaderFontLibraryHolder {
    var instance: ReaderFontLibrary? = null
}

@Composable
actual fun rememberReaderFontLibrary(): ReaderFontLibrary {
    val application = LocalContext.current.applicationContext
    return remember(application) {
        synchronized(ReaderFontLibraryHolder) {
            ReaderFontLibraryHolder.instance
                ?: ReaderFontLibrary(
                    AndroidReaderFontFiles(application),
                    SharedPreferencesSettings(
                        application.getSharedPreferences("reader-font-library", Context.MODE_PRIVATE),
                    ),
                )
                    .also { ReaderFontLibraryHolder.instance = it }
        }
    }
}
