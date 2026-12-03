package com.yeobaek.core.readerfonts

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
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
    fun readFailureReportsReadFailedAndClosesTheHandle() {
        withFile(byteArrayOf(1, 2, 3)) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForWritingAtPath(path))
            val descriptor = handle.fileDescriptor
            assertProblem(ReaderFontProblem.READ_FAILED) { handle.readAndCloseReaderFontData(4u) }
            assertEquals(-1, fcntl(descriptor, F_GETFD))
        }
    }

    @Test
    fun alreadyClosedHandleReportsReadFailed() {
        withFile(byteArrayOf(1)) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            assertTrue(handle.closeAndReturnError(null))
            assertProblem(ReaderFontProblem.READ_FAILED) { handle.readAndCloseReaderFontData(4u) }
        }
    }

    @Test
    fun readsExpectedBytesAndClosesTheHandle() {
        val expected = byteArrayOf(0, 1, 2, -1)
        withFile(expected) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            val descriptor = handle.fileDescriptor
            val data = handle.readAndCloseReaderFontData(8u)
            assertEquals(expected.size.toULong(), data.length)
            assertContentEquals(expected, requireNotNull(data.bytes).reinterpret<ByteVar>().readBytes(expected.size))
            assertEquals(-1, fcntl(descriptor, F_GETFD))
        }
    }

    @Test
    fun emptyFileReturnsEmptyDataWithoutAnIoFailure() {
        withFile(byteArrayOf()) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            assertEquals(0uL, handle.readAndCloseReaderFontData(8u).length)
        }
    }

    @Test
    fun readsAtMostTwentyMegabytesPlusOneByteToDetectOversizedFonts() {
        val limit = 20 * 1024 * 1024
        withFile(ByteArray(limit + 64)) { path ->
            val handle = requireNotNull(NSFileHandle.fileHandleForReadingAtPath(path))
            val data = handle.readAndCloseReaderFontData((limit + 1).toULong())
            assertEquals((limit + 1).toULong(), data.length)
        }
    }

    @Test
    fun missingPathIsAbsentForProbeAndRead() {
        val url = NSURL.fileURLWithPath(temporaryPath())
        assertFalse(url.readerFontExists())
        assertNull(url.readReaderFontData(4u))
    }

    @Test
    fun unresolvableParentReportsReadFailedForProbeAndRead() {
        val path = temporaryPath()
        val manager = NSFileManager.defaultManager
        check(manager.createSymbolicLinkAtPath(path, path, null))
        try {
            val url = NSURL.fileURLWithPath("$path/font")
            assertProblem(ReaderFontProblem.READ_FAILED) { url.readerFontExists() }
            assertProblem(ReaderFontProblem.READ_FAILED) { url.readReaderFontData(4u) }
        } finally {
            check(manager.removeItemAtPath(path, null))
        }
    }

    @Test
    fun storedFileReadDistinguishesValidEmptyAndOversizedData() {
        withFile(byteArrayOf(1, 2)) { path ->
            val url = NSURL.fileURLWithPath(path)
            assertTrue(url.readerFontExists())
            assertEquals(2uL, url.readReaderFontData(2u)?.length)
            assertProblem(ReaderFontProblem.TOO_LARGE) { url.readReaderFontData(1u) }
        }
        withFile(byteArrayOf()) { path ->
            assertProblem(ReaderFontProblem.INVALID_FILE) { NSURL.fileURLWithPath(path).readReaderFontData(4u) }
        }
    }

    private fun assertProblem(expected: ReaderFontProblem, block: () -> Unit) {
        assertEquals(expected, assertFailsWith<ReaderFontException>(block = block).problem)
    }

    private fun temporaryPath(): String = NSTemporaryDirectory() + "ios-font-read-test-${Uuid.random()}.font"

    private fun withFile(bytes: ByteArray, block: (String) -> Unit) {
        val path = temporaryPath()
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
