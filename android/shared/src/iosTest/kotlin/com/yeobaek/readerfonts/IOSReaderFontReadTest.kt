package com.yeobaek.core.readerfonts

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.fileDescriptor
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.fileHandleForWritingAtPath
import platform.Foundation.writeToURL
import platform.posix.F_GETFD
import platform.posix.fcntl

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IOSReaderFontReadTest {
    @Test
    fun readFailureReturnsNullAndClosesTheHandleInsteadOfTerminatingTheApp() {
        withFile(byteArrayOf(1, 2, 3)) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForWritingAtPath(path))
            val descriptor = handle.fileDescriptor
            assertNull(handle.readAndCloseReaderFontData(4u))
            assertEquals(-1, fcntl(descriptor, F_GETFD))
        }
    }

    @Test
    fun alreadyClosedHandleReturnsNullInsteadOfTerminatingTheApp() {
        withFile(byteArrayOf(1)) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            assertTrue(handle.closeAndReturnError(null))
            assertNull(handle.readAndCloseReaderFontData(4u))
        }
    }

    @Test
    fun readsExpectedBytesAndClosesTheHandle() {
        val expected = byteArrayOf(0, 1, 2, -1)
        withFile(expected) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            val descriptor = handle.fileDescriptor
            val data = assertNotNull(handle.readAndCloseReaderFontData(8u))
            assertEquals(expected.size.toULong(), data.length)
            assertContentEquals(expected, requireNotNull(data.bytes).reinterpret<ByteVar>().readBytes(expected.size))
            assertEquals(-1, fcntl(descriptor, F_GETFD))
        }
    }

    @Test
    fun emptyFileReturnsEmptyDataWithoutAnIoFailure() {
        withFile(byteArrayOf()) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            assertEquals(0uL, assertNotNull(handle.readAndCloseReaderFontData(8u)).length)
        }
    }

    @Test
    fun readsAtMostTwentyMegabytesPlusOneByteToDetectOversizedFonts() {
        val limit = 20 * 1024 * 1024
        withFile(ByteArray(limit + 64)) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            val data = assertNotNull(handle.readAndCloseReaderFontData((limit + 1).toULong()))
            assertEquals((limit + 1).toULong(), data.length)
        }
    }

    private fun withFile(bytes: ByteArray, block: (String) -> Unit) {
        val path = NSTemporaryDirectory() + "ios-font-read-test-${Uuid.random()}.font"
        val data = if (bytes.isEmpty()) {
            NSData()
        } else {
            bytes.usePinned {
                NSData.create(bytes = it.addressOf(0), length = bytes.size.toULong())
            }
        }
        check(data.writeToURL(NSURL.fileURLWithPath(path), atomically = true))
        try {
            block(path)
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }
}
