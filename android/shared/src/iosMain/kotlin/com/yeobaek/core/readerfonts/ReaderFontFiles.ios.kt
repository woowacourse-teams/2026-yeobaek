package com.yeobaek.core.readerfonts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.platform.Typeface
import com.russhwolf.settings.Settings
import com.yeobaek.core.readersettings.ReaderFont
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Data
import org.jetbrains.skia.FontMgr
import platform.CoreCrypto.CC_SHA256
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.closeFile
import platform.Foundation.create
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.readDataOfLength
import platform.Foundation.writeToURL
import platform.posix.memcpy

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IOSReaderFontFiles(private val customDirectory: NSURL? = null) : ReaderFontFiles {
    private val directory: NSURL by lazy {
        customDirectory
            ?: (
                NSFileManager.defaultManager.URLsForDirectory(
                    NSApplicationSupportDirectory,
                    NSUserDomainMask,
                ).first() as NSURL
                )
                .URLByAppendingPathComponent("reader-fonts", true)!!
    }

    private fun file(id: String): NSURL {
        ReaderFont.Added(id)
        return requireNotNull(directory.URLByAppendingPathComponent("$id.font", false))
    }

    override suspend fun exists(id: String): Boolean = withContext(Dispatchers.IO) {
        NSFileManager.defaultManager.fileExistsAtPath(requireNotNull(file(id).path))
    }

    override suspend fun read(id: String): ByteArray? = withContext(Dispatchers.IO) {
        val handle = NSFileHandle.fileHandleForReadingAtPath(requireNotNull(file(id).path)) ?: return@withContext null
        try {
            val data = handle.readDataOfLength((MAX_READER_FONT_BYTES + 1).toULong())
            if (data.length == 0uL || data.length > MAX_READER_FONT_BYTES.toULong()) null else data.fontBytes()
        } finally {
            handle.closeFile()
        }
    }

    override suspend fun write(id: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        check(NSFileManager.defaultManager.createDirectoryAtURL(directory, true, null, null))
        val data = bytes.usePinned { NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong()) }
        check(data.writeToURL(file(id), atomically = true)) { "Could not save reader font" }
    }

    override suspend fun delete(id: String) = withContext(Dispatchers.IO) {
        val url = file(id)
        val manager = NSFileManager.defaultManager
        if (manager.fileExistsAtPath(requireNotNull(url.path))) check(manager.removeItemAtURL(url, null))
    }

    override suspend fun loadFamily(id: String, bytes: ByteArray): FontFamily? = withContext(Dispatchers.IO) {
        val data = Data.makeFromBytes(bytes)
        try {
            FontMgr.default.makeFromData(data)?.let { FontFamily(Typeface(it, alias = id)) }
        } finally {
            data.close()
        }
    }

    override fun sha256(bytes: ByteArray): String {
        val result = ByteArray(32)
        bytes.usePinned { input ->
            result.usePinned { output ->
                CC_SHA256(input.addressOf(0), bytes.size.toUInt(), output.addressOf(0).reinterpret())
            }
        }
        return result.joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal fun NSData.fontBytes(): ByteArray = ByteArray(length.toInt()).also { target ->
    if (target.isNotEmpty()) target.usePinned { memcpy(it.addressOf(0), bytes, length) }
}

private val readerFontLibrary by lazy { ReaderFontLibrary(IOSReaderFontFiles(), Settings()) }

@Composable
actual fun rememberReaderFontLibrary(): ReaderFontLibrary = remember { readerFontLibrary }
